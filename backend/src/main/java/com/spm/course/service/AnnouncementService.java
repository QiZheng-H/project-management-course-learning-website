package com.spm.course.service;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.PageResponse;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.course.dto.AnnouncementDtos.AnnouncementCreateRequest;
import com.spm.course.dto.AnnouncementDtos.AnnouncementData;
import com.spm.course.dto.AnnouncementDtos.AnnouncementDeleteData;
import com.spm.course.dto.AnnouncementDtos.AnnouncementPinRequest;
import com.spm.course.dto.AnnouncementDtos.AnnouncementUpdateRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 1.3.2 课程公告服务。教师/管理员维护草稿、发布、置顶与删除；学员仅在已选且课程 PUBLISHED 时
 * 看到 PUBLISHED 公告。置顶只影响排序，不绕过发布状态。
 */
@Service
public class AnnouncementService {

    private static final Set<String> STATUSES = Set.of("DRAFT", "PUBLISHED", "ARCHIVED");
    private static final int MAX_CONTENT_LENGTH = 20_000;

    private final JdbcTemplate jdbcTemplate;
    private final CourseAccessService courseAccessService;

    public AnnouncementService(JdbcTemplate jdbcTemplate, CourseAccessService courseAccessService) {
        this.jdbcTemplate = jdbcTemplate;
        this.courseAccessService = courseAccessService;
    }

    public PageResponse<AnnouncementData> listAnnouncements(
            UserPrincipal principal, long courseId, String status, int page, int size) {
        validatePage(page, size);
        if (courseId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "courseId 必须是正整数");
        }
        CourseAccessDecision access = evaluate(principal, courseId);
        if (!access.courseExists() || !access.canView()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "公告不存在或不可见");
        }
        String normalizedStatus = status == null || status.isBlank() ? null : normalizeStatus(status);
        if (!access.canTeach()) {
            // 学员不能通过 status 选择草稿/归档，始终只看已发布公告。
            normalizedStatus = "PUBLISHED";
        }
        List<Object> args = new ArrayList<>();
        args.add(courseId);
        StringBuilder where = new StringBuilder(" WHERE course_id = ?");
        if (normalizedStatus != null) {
            where.append(" AND status = ?");
            args.add(normalizedStatus);
        }
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM announcement" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((page - 1) * size);
        List<AnnouncementRow> rows = jdbcTemplate.query("""
                SELECT * FROM announcement
                """ + where + """
                 ORDER BY pinned DESC,
                          COALESCE(published_at, updated_at) DESC,
                          id DESC
                 LIMIT ? OFFSET ?
                """, (rs, rowNum) -> mapRow(rs), pageArgs.toArray());
        return new PageResponse<>(rows.stream().map(this::toData).toList(),
                total == null ? 0 : total, page, size);
    }

    public AnnouncementData getAnnouncement(UserPrincipal principal, long announcementId) {
        AnnouncementRow row = loadRow(announcementId);
        CourseAccessDecision access = evaluate(principal, row.courseId());
        if (!access.courseExists() || !access.canView()
                || (!access.canTeach() && !"PUBLISHED".equals(row.status()))) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "公告不存在或不可见");
        }
        return toData(row);
    }

    @Transactional
    public AnnouncementData createAnnouncement(
            UserPrincipal principal, AnnouncementCreateRequest request) {
        if (request == null || request.courseId() == null || request.courseId() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "courseId 必须是正整数");
        }
        requireTeach(principal, request.courseId());
        String title = normalizeTitle(request.title());
        String content = normalizeContent(request.content());
        String status = request.status() == null ? "DRAFT" : normalizeStatus(request.status());
        boolean pinned = Boolean.TRUE.equals(request.pinned());
        LocalDateTime now = CourseJdbcSupport.now();
        LocalDateTime publishedAt = "PUBLISHED".equals(status) ? now : null;
        long announcementId = CourseJdbcSupport.insert(jdbcTemplate, """
                INSERT INTO announcement (
                    course_id, title, content, status, pinned, published_at,
                    created_at, updated_at, created_by, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, request.courseId(), title, content, status, pinned, publishedAt,
                now, now, principal.id(), principal.id());
        return toData(loadRow(announcementId));
    }

    @Transactional
    public AnnouncementData updateAnnouncement(
            UserPrincipal principal, long announcementId, AnnouncementUpdateRequest request) {
        AnnouncementRow existing = loadRow(announcementId);
        requireTeach(principal, existing.courseId());
        if (request == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "请求体不能为空");
        }
        String title = normalizeTitle(request.title());
        String content = normalizeContent(request.content());
        String status = normalizeStatus(request.status());
        if (request.pinned() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "pinned 不能为空");
        }
        boolean pinned = request.pinned();
        LocalDateTime now = CourseJdbcSupport.now();
        LocalDateTime publishedAt;
        if ("PUBLISHED".equals(status)) {
            publishedAt = existing.publishedAt() == null ? now : existing.publishedAt().toLocalDateTime();
        } else {
            publishedAt = null;
        }
        jdbcTemplate.update("""
                UPDATE announcement
                SET title = ?, content = ?, status = ?, pinned = ?, published_at = ?,
                    updated_at = ?, updated_by = ?
                WHERE id = ?
                """, title, content, status, pinned, publishedAt, now, principal.id(), announcementId);
        return toData(loadRow(announcementId));
    }

    @Transactional
    public AnnouncementData pinAnnouncement(
            UserPrincipal principal, long announcementId, AnnouncementPinRequest request) {
        AnnouncementRow existing = loadRow(announcementId);
        requireTeach(principal, existing.courseId());
        if (request == null || request.pinned() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "pinned 不能为空");
        }
        LocalDateTime now = CourseJdbcSupport.now();
        jdbcTemplate.update("""
                UPDATE announcement SET pinned = ?, updated_at = ?, updated_by = ?
                WHERE id = ?
                """, request.pinned(), now, principal.id(), announcementId);
        return toData(loadRow(announcementId));
    }

    @Transactional
    public AnnouncementDeleteData deleteAnnouncement(UserPrincipal principal, long announcementId) {
        AnnouncementRow existing = loadRow(announcementId);
        requireTeach(principal, existing.courseId());
        jdbcTemplate.update("DELETE FROM announcement WHERE id = ?", announcementId);
        return new AnnouncementDeleteData(announcementId, true);
    }

    private AnnouncementRow loadRow(long announcementId) {
        List<AnnouncementRow> rows = jdbcTemplate.query(
                "SELECT * FROM announcement WHERE id = ?", (rs, rowNum) -> mapRow(rs), announcementId);
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "公告不存在或不可见");
        }
        return rows.get(0);
    }

    private AnnouncementRow mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new AnnouncementRow(
                rs.getLong("id"),
                rs.getLong("course_id"),
                rs.getString("title"),
                rs.getString("content"),
                rs.getString("status"),
                rs.getBoolean("pinned"),
                CourseJdbcSupport.toOffset(rs.getTimestamp("published_at")),
                (Long) rs.getObject("created_by", Long.class),
                CourseJdbcSupport.toOffset(rs.getTimestamp("created_at")),
                CourseJdbcSupport.toOffset(rs.getTimestamp("updated_at")));
    }

    private AnnouncementData toData(AnnouncementRow row) {
        return new AnnouncementData(row.id(), row.courseId(), row.title(), row.content(),
                row.status(), row.pinned(), row.publishedAt(), row.createdBy(),
                row.createdAt(), row.updatedAt());
    }

    private void requireTeach(UserPrincipal principal, long courseId) {
        CourseAccessDecision access = evaluate(principal, courseId);
        if (!access.courseExists() || !access.canTeach()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "公告不存在或不可见");
        }
    }

    private CourseAccessDecision evaluate(UserPrincipal principal, long courseId) {
        return courseAccessService.evaluate(courseId,
                new CourseAccessActor(principal.id(), principal.roles()));
    }

    private static String normalizeTitle(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty() || value.length() > 200) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "公告标题不能为空且不超过 200 个字符");
        }
        return value;
    }

    private static String normalizeContent(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty() || value.length() > MAX_CONTENT_LENGTH) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "公告内容不能为空且不超过 20000 个字符");
        }
        return value;
    }

    private static String normalizeStatus(String raw) {
        String value = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(value)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "公告状态只能是 DRAFT、PUBLISHED 或 ARCHIVED");
        }
        return value;
    }

    private static void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "page 必须大于等于 1，size 必须在 1–100 之间");
        }
    }

    private record AnnouncementRow(
            long id,
            long courseId,
            String title,
            String content,
            String status,
            boolean pinned,
            java.time.OffsetDateTime publishedAt,
            Long createdBy,
            java.time.OffsetDateTime createdAt,
            java.time.OffsetDateTime updatedAt) {
    }
}
