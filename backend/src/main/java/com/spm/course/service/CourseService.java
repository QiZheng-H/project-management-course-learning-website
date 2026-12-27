package com.spm.course.service;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.PageResponse;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.course.dto.CourseDtos.ChapterUpsertRequest;
import com.spm.course.dto.CourseDtos.CourseChapterData;
import com.spm.course.dto.CourseDtos.CourseCreateRequest;
import com.spm.course.dto.CourseDtos.CourseDetailData;
import com.spm.course.dto.CourseDtos.CourseSummaryData;
import com.spm.course.dto.CourseDtos.CourseUpdateRequest;
import com.spm.course.dto.CourseDtos.TeachingTeamMemberData;
import com.spm.user.service.UserAccountLookup;
import com.spm.user.service.UserAccountService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 1.3.2 课程与资源服务：课程、章节与教学团队。
 * 模块只写 course* 表；跨模块账号只读通过 UserAccountService，访问判定通过 CourseAccessService。
 */
@Service
public class CourseService {

    private static final Pattern COURSE_CODE = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");
    private static final Set<String> COURSE_STATUSES = Set.of("DRAFT", "PUBLISHED", "ARCHIVED");
    private static final Set<String> CHAPTER_STATUSES = Set.of("DRAFT", "PUBLISHED");

    private final JdbcTemplate jdbcTemplate;
    private final CourseAccessService courseAccessService;
    private final UserAccountService userAccountService;

    public CourseService(JdbcTemplate jdbcTemplate, CourseAccessService courseAccessService,
                         UserAccountService userAccountService) {
        this.jdbcTemplate = jdbcTemplate;
        this.courseAccessService = courseAccessService;
        this.userAccountService = userAccountService;
    }

    public PageResponse<CourseSummaryData> listCourses(
            UserPrincipal principal, String keyword, int page, int size) {
        validatePage(page, size);
        String normalizedKeyword = normalizeKeyword(keyword);
        List<String> roles = principal.roles();
        boolean admin = roles.contains("ADMIN");
        boolean teacher = roles.contains("TEACHER");
        boolean student = roles.contains("STUDENT");

        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (!admin) {
            if (teacher) {
                where.append("""
                         AND EXISTS (
                             SELECT 1 FROM course_teaching_team team
                             WHERE team.course_id = c.id AND team.user_id = ?
                         )
                        """);
                args.add(principal.id());
            } else if (student) {
                where.append(" AND c.status = 'PUBLISHED'");
            } else {
                where.append(" AND 1 = 0");
            }
        }
        if (normalizedKeyword != null) {
            where.append("""
                     AND (
                         LOCATE(LOWER(?), LOWER(c.title)) > 0
                         OR LOCATE(LOWER(?), LOWER(c.course_code)) > 0
                     )
                    """);
            args.add(normalizedKeyword);
            args.add(normalizedKeyword);
        }

        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM course c" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((page - 1) * size);
        List<CourseRow> rows = jdbcTemplate.query(
                "SELECT c.id, c.course_code, c.title, c.summary, c.description, c.status,"
                        + " c.created_at, c.updated_at"
                        + " FROM course c" + where
                        + " ORDER BY c.updated_at DESC, c.id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> new CourseRow(
                        rs.getLong("id"),
                        rs.getString("course_code"),
                        rs.getString("title"),
                        rs.getString("summary"),
                        rs.getString("description"),
                        rs.getString("status"),
                        CourseJdbcSupport.toOffset(rs.getTimestamp("created_at")),
                        CourseJdbcSupport.toOffset(rs.getTimestamp("updated_at"))),
                pageArgs.toArray());
        return new PageResponse<>(rows.stream().map(this::toSummary).toList(),
                total == null ? 0 : total, page, size);
    }

    public CourseDetailData getCourse(UserPrincipal principal, long courseId) {
        CourseAccessDecision access = evaluate(principal, courseId);
        if (!access.courseExists() || !access.canView()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
        }
        return loadCourseDetail(courseId, access.canTeach());
    }

    @Transactional
    public CourseDetailData createCourse(UserPrincipal principal, CourseCreateRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "请求体不能为空");
        }
        String courseCode = normalizeCourseCode(request.courseCode());
        String title = normalizeTitle(request.title());
        String summary = normalizeSummary(request.summary());
        String description = blankToNull(request.description());
        Integer duplicate = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM course WHERE LOWER(course_code) = LOWER(?)",
                Integer.class, courseCode);
        if (duplicate != null && duplicate > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "课程编码已存在");
        }

        LocalDateTime now = CourseJdbcSupport.now();
        long courseId;
        try {
            courseId = CourseJdbcSupport.insert(jdbcTemplate, """
                    INSERT INTO course (
                        course_code, title, summary, description, status,
                        created_at, updated_at, created_by, updated_by
                    ) VALUES (?, ?, ?, ?, 'DRAFT', ?, ?, ?, ?)
                    """, courseCode, title, summary, description, now, now, principal.id(), principal.id());
        } catch (DuplicateKeyException exception) {
            // 并发创建由 uk_course_code 唯一约束兜底，不向前端暴露 SQL 细节。
            throw new BusinessException(ErrorCode.CONFLICT, "课程编码已存在");
        }

        // 教师创建的课程由服务端自动登记为教学团队负责人；纯管理员创建时不伪造教师成员。
        if (principal.roles().contains("TEACHER")) {
            jdbcTemplate.update("""
                    INSERT INTO course_teaching_team (
                        course_id, user_id, team_role, created_at, updated_at, created_by, updated_by
                    ) VALUES (?, ?, 'LEAD_TEACHER', ?, ?, ?, ?)
                    """, courseId, principal.id(), now, now, principal.id(), principal.id());
        }
        return loadCourseDetail(courseId, true);
    }

    @Transactional
    public CourseDetailData updateCourse(
            UserPrincipal principal, long courseId, CourseUpdateRequest request) {
        CourseAccessDecision access = requireManage(principal, courseId);
        if (request == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "请求体不能为空");
        }
        String title = normalizeTitle(request.title());
        String summary = normalizeSummary(request.summary());
        String description = blankToNull(request.description());
        String status = normalizeCourseStatus(request.status());
        LocalDateTime now = CourseJdbcSupport.now();
        jdbcTemplate.update("""
                UPDATE course
                SET title = ?, summary = ?, description = ?, status = ?,
                    updated_at = ?, updated_by = ?
                WHERE id = ?
                """, title, summary, description, status, now, principal.id(), courseId);
        return loadCourseDetail(courseId, access.canTeach());
    }

    /**
     * 新增章节。只有课程负责人或 ADMIN 可写；普通教学团队成员可见课程但不能修改元数据。
     */
    @Transactional
    public CourseChapterData createChapter(
            UserPrincipal principal, long courseId, ChapterUpsertRequest request) {
        requireManage(principal, courseId);
        ChapterValues values = normalizeChapter(request);
        ensureParentBelongsToCourse(courseId, values.parentId(), null);
        LocalDateTime now = CourseJdbcSupport.now();
        long chapterId = CourseJdbcSupport.insert(jdbcTemplate, """
                INSERT INTO course_chapter (
                    course_id, parent_id, title, content, sort_order, status,
                    created_at, updated_at, created_by, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, courseId, values.parentId(), values.title(), values.content(), values.sortOrder(),
                values.status(), now, now, principal.id(), principal.id());
        return loadChapter(courseId, chapterId);
    }

    @Transactional
    public CourseChapterData updateChapter(
            UserPrincipal principal, long courseId, long chapterId, ChapterUpsertRequest request) {
        requireManage(principal, courseId);
        loadChapter(courseId, chapterId);
        ChapterValues values = normalizeChapter(request);
        ensureParentBelongsToCourse(courseId, values.parentId(), chapterId);
        LocalDateTime now = CourseJdbcSupport.now();
        jdbcTemplate.update("""
                UPDATE course_chapter
                SET parent_id = ?, title = ?, content = ?, sort_order = ?, status = ?,
                    updated_at = ?, updated_by = ?
                WHERE id = ? AND course_id = ?
                """, values.parentId(), values.title(), values.content(), values.sortOrder(),
                values.status(), now, principal.id(), chapterId, courseId);
        return loadChapter(courseId, chapterId);
    }

    @Transactional
    public Long deleteChapter(UserPrincipal principal, long courseId, long chapterId) {
        requireManage(principal, courseId);
        List<ChapterTreeRow> rows = jdbcTemplate.query(
                "SELECT id, parent_id, status FROM course_chapter WHERE course_id = ?",
                (rs, rowNum) -> new ChapterTreeRow(
                        rs.getLong("id"),
                        (Long) rs.getObject("parent_id", Long.class),
                        rs.getString("status")),
                courseId);
        Map<Long, ChapterTreeRow> byId = rows.stream()
                .collect(Collectors.toMap(ChapterTreeRow::id, Function.identity()));
        if (!byId.containsKey(chapterId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "章节不存在或不属于该课程");
        }
        Map<Long, List<Long>> childrenByParent = new HashMap<>();
        for (ChapterTreeRow row : rows) {
            if (row.parentId() != null) {
                childrenByParent.computeIfAbsent(row.parentId(), ignored -> new ArrayList<>()).add(row.id());
            }
        }
        List<Long> subtree = new ArrayList<>();
        List<Long> queue = new ArrayList<>();
        queue.add(chapterId);
        Set<Long> visited = new HashSet<>();
        while (!queue.isEmpty()) {
            Long current = queue.remove(0);
            if (!visited.add(current)) {
                continue;
            }
            subtree.add(current);
            queue.addAll(childrenByParent.getOrDefault(current, List.of()));
        }
        if (subtree.stream().anyMatch(id -> "PUBLISHED".equals(byId.get(id).status()))) {
            throw new BusinessException(ErrorCode.CONFLICT, "章节或其子章节已发布，请先调整为草稿后再删除");
        }
        // 从叶子向根删除，兼容外键 ON DELETE CASCADE，同时不误删其他课程章节。
        for (int index = subtree.size() - 1; index >= 0; index--) {
            jdbcTemplate.update("DELETE FROM course_chapter WHERE id = ? AND course_id = ?",
                    subtree.get(index), courseId);
        }
        return chapterId;
    }

    public List<TeachingTeamMemberData> loadTeachingTeam(long courseId) {
        List<TeamRow> rows = jdbcTemplate.query("""
                SELECT user_id, team_role FROM course_teaching_team
                WHERE course_id = ?
                ORDER BY CASE team_role
                    WHEN 'LEAD_TEACHER' THEN 0 WHEN 'TEACHER' THEN 1 ELSE 2 END,
                    user_id
                """, (rs, rowNum) -> new TeamRow(rs.getLong("user_id"), rs.getString("team_role")), courseId);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, UserAccountLookup> accounts = userAccountService.findAccountsByIds(
                        rows.stream().map(TeamRow::userId).toList())
                .stream()
                .collect(Collectors.toMap(UserAccountLookup::id, Function.identity(), (left, right) -> left));
        return rows.stream().map(row -> {
            UserAccountLookup account = accounts.get(row.userId());
            String username = account == null ? "user-" + row.userId() : account.username();
            String displayName = account == null ? "用户 #" + row.userId() : account.displayName();
            return new TeachingTeamMemberData(row.userId(), username, displayName, row.teamRole());
        }).toList();
    }

    private CourseDetailData loadCourseDetail(long courseId, boolean includeDraftChapters) {
        CourseRow row = loadCourseRow(courseId);
        return new CourseDetailData(
                row.id(), row.courseCode(), row.title(), row.summary(), row.description(), row.status(),
                loadChapters(courseId, includeDraftChapters),
                loadTeachingTeam(courseId),
                row.createdAt(), row.updatedAt());
    }

    private CourseRow loadCourseRow(long courseId) {
        List<CourseRow> rows = jdbcTemplate.query("""
                SELECT id, course_code, title, summary, description, status, created_at, updated_at
                FROM course WHERE id = ?
                """, (rs, rowNum) -> new CourseRow(
                rs.getLong("id"),
                rs.getString("course_code"),
                rs.getString("title"),
                rs.getString("summary"),
                rs.getString("description"),
                rs.getString("status"),
                CourseJdbcSupport.toOffset(rs.getTimestamp("created_at")),
                CourseJdbcSupport.toOffset(rs.getTimestamp("updated_at"))), courseId);
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
        }
        return rows.get(0);
    }

    /**
     * 按 parentId 构造树形顺序返回扁平的章节列表：根章节及兄弟按 sortOrder、id 排序，子章节紧邻父章节。
     * 学员端只传入已发布章节，因此父章节未发布时，已发布的子章节会作为可见根节点返回。
     */
    private List<CourseChapterData> loadChapters(long courseId, boolean includeDraft) {
        List<ChapterRow> rows = jdbcTemplate.query("""
                SELECT id, course_id, parent_id, title, content, sort_order, status, created_at, updated_at
                FROM course_chapter
                WHERE course_id = ? AND (? = TRUE OR status = 'PUBLISHED')
                ORDER BY sort_order, id
                """, (rs, rowNum) -> new ChapterRow(
                rs.getLong("id"),
                rs.getLong("course_id"),
                (Long) rs.getObject("parent_id", Long.class),
                rs.getString("title"),
                rs.getString("content"),
                rs.getInt("sort_order"),
                rs.getString("status"),
                CourseJdbcSupport.toOffset(rs.getTimestamp("created_at")),
                CourseJdbcSupport.toOffset(rs.getTimestamp("updated_at"))), courseId, includeDraft);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, ChapterRow> byId = rows.stream()
                .collect(Collectors.toMap(ChapterRow::id, Function.identity(), (left, right) -> left));
        Map<Long, List<ChapterRow>> children = new HashMap<>();
        List<ChapterRow> roots = new ArrayList<>();
        for (ChapterRow row : rows) {
            if (row.parentId() == null || !byId.containsKey(row.parentId())) {
                roots.add(row);
            } else {
                children.computeIfAbsent(row.parentId(), ignored -> new ArrayList<>()).add(row);
            }
        }
        Comparator<ChapterRow> order = Comparator.comparingInt(ChapterRow::sortOrder)
                .thenComparingLong(ChapterRow::id);
        roots.sort(order);
        children.values().forEach(list -> list.sort(order));
        List<CourseChapterData> result = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        for (ChapterRow root : roots) {
            appendChapter(root, children, visited, result);
        }
        return List.copyOf(result);
    }

    private void appendChapter(ChapterRow row, Map<Long, List<ChapterRow>> children,
                               Set<Long> visited, List<CourseChapterData> result) {
        if (!visited.add(row.id())) {
            return;
        }
        result.add(toChapterData(row));
        for (ChapterRow child : children.getOrDefault(row.id(), List.of())) {
            appendChapter(child, children, visited, result);
        }
    }

    private CourseChapterData loadChapter(long courseId, long chapterId) {
        List<CourseChapterData> rows = jdbcTemplate.query("""
                SELECT id, course_id, parent_id, title, content, sort_order, status, created_at, updated_at
                FROM course_chapter WHERE id = ? AND course_id = ?
                """, (rs, rowNum) -> new CourseChapterData(
                rs.getLong("id"),
                rs.getLong("course_id"),
                (Long) rs.getObject("parent_id", Long.class),
                rs.getString("title"),
                rs.getString("content"),
                rs.getInt("sort_order"),
                rs.getString("status"),
                CourseJdbcSupport.toOffset(rs.getTimestamp("created_at")),
                CourseJdbcSupport.toOffset(rs.getTimestamp("updated_at"))), chapterId, courseId);
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "章节不存在或不属于该课程");
        }
        return rows.get(0);
    }

    private void ensureParentBelongsToCourse(long courseId, Long parentId, Long editingChapterId) {
        if (parentId == null) {
            return;
        }
        if (parentId.equals(editingChapterId)) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "不能把章节设置为自身或其后代");
        }
        List<ParentLink> links = jdbcTemplate.query(
                "SELECT id, parent_id FROM course_chapter WHERE course_id = ?",
                (rs, rowNum) -> new ParentLink(
                        rs.getLong("id"), (Long) rs.getObject("parent_id", Long.class)), courseId);
        Map<Long, Long> parents = links.stream()
                .filter(link -> link.parentId() != null)
                .collect(Collectors.toMap(ParentLink::id, ParentLink::parentId, (left, right) -> left));
        if (links.stream().noneMatch(link -> link.id() == parentId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "父章节不存在或不属于该课程");
        }
        if (editingChapterId != null) {
            Set<Long> visited = new HashSet<>();
            Long cursor = parentId;
            while (cursor != null) {
                if (cursor.equals(editingChapterId)) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "不能把章节设置为自身或其后代");
                }
                if (!visited.add(cursor)) {
                    throw new BusinessException(ErrorCode.CONFLICT, "章节树存在环，请先修复章节结构");
                }
                cursor = parents.get(cursor);
            }
        }
    }

    /**
     * 写课程元数据/章节/团队的统一权限入口：团队外教师按不可见 404 处理，团队内非负责人返回 403。
     */
    public CourseAccessDecision requireManage(UserPrincipal principal, long courseId) {
        CourseAccessDecision access = evaluate(principal, courseId);
        if (!access.courseExists() || !access.canTeach()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
        }
        if (!access.canManageCourse()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅课程负责人或管理员可操作");
        }
        return access;
    }

    private CourseAccessDecision evaluate(UserPrincipal principal, long courseId) {
        return courseAccessService.evaluate(courseId,
                new CourseAccessActor(principal.id(), principal.roles()));
    }

    private CourseSummaryData toSummary(CourseRow row) {
        return new CourseSummaryData(row.id(), row.courseCode(), row.title(), row.summary(), row.status(),
                row.createdAt(), row.updatedAt());
    }

    private CourseChapterData toChapterData(ChapterRow row) {
        return new CourseChapterData(row.id(), row.courseId(), row.parentId(), row.title(), row.content(),
                row.sortOrder(), row.status(), row.createdAt(), row.updatedAt());
    }

    private ChapterValues normalizeChapter(ChapterUpsertRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "请求体不能为空");
        }
        String title = normalizeTitle(request.title());
        if (request.sortOrder() == null || request.sortOrder() < 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "sortOrder 不能为空且不能小于 0");
        }
        if (request.parentId() != null && request.parentId() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "parentId 不合法");
        }
        String status = normalizeEnum(request.status(), CHAPTER_STATUSES, "章节状态只能是 DRAFT 或 PUBLISHED");
        return new ChapterValues(request.parentId(), title, request.content(), request.sortOrder(), status);
    }

    private String normalizeCourseCode(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (!COURSE_CODE.matcher(value).matches()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "courseCode 只能包含字母、数字、下划线与连字符，长度 1–32 个字符");
        }
        return value;
    }

    private String normalizeTitle(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty() || value.length() > 200) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "标题不能为空且不超过 200 个字符");
        }
        return value;
    }

    private String normalizeSummary(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > 1000) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "摘要不能超过 1000 个字符");
        }
        return value.isEmpty() ? null : value;
    }

    private String normalizeCourseStatus(String raw) {
        return normalizeEnum(raw, COURSE_STATUSES, "课程状态只能是 DRAFT、PUBLISHED 或 ARCHIVED");
    }

    private String normalizeEnum(String raw, Set<String> allowed, String message) {
        String value = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(value)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, message);
        }
        return value;
    }

    private String normalizeKeyword(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "keyword 不能超过 100 个字符");
        }
        return value;
    }

    private static void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "page 必须大于等于 1，size 必须在 1–100 之间");
        }
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private record CourseRow(
            long id,
            String courseCode,
            String title,
            String summary,
            String description,
            String status,
            java.time.OffsetDateTime createdAt,
            java.time.OffsetDateTime updatedAt) {
    }

    private record ChapterRow(
            long id,
            long courseId,
            Long parentId,
            String title,
            String content,
            int sortOrder,
            String status,
            java.time.OffsetDateTime createdAt,
            java.time.OffsetDateTime updatedAt) {
    }

    private record ChapterTreeRow(long id, Long parentId, String status) {
    }

    private record ParentLink(long id, Long parentId) {
    }

    private record TeamRow(long userId, String teamRole) {
    }

    private record ChapterValues(
            Long parentId,
            String title,
            String content,
            int sortOrder,
            String status) {
    }
}
