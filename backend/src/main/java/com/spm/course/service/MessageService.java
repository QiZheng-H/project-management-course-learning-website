package com.spm.course.service;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.PageResponse;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.course.dto.MessageDtos.MessageCreateRequest;
import com.spm.course.dto.MessageDtos.MessageData;
import com.spm.course.dto.MessageDtos.MessageDeleteData;
import com.spm.user.service.UserAccountLookup;
import com.spm.user.service.UserAccountService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 1.3.2 课程留言板服务。
 *
 * <p>留言属于某门课程，作者固定取当前登录主体（不信任前端 authorId）。列表按主留言分页并内嵌一层回复；
 * 回复只能指向同课程的主留言；作者可删除自己的留言，课程管理者（管理员/课程负责人）可删除本课程任意留言，
 * 删除主留言时由数据库外键级联删除其回复。可见性完全复用 {@link CourseAccessService} 的课程访问规则。</p>
 */
@Service
public class MessageService {

    private static final int MAX_CONTENT_LENGTH = 1000;
    private static final String MESSAGE_NOT_VISIBLE = "课程留言不存在或不可见";
    private static final String REPLY_TARGET_INVALID = "回复的父留言不存在或不属于该课程";

    private final JdbcTemplate jdbcTemplate;
    private final CourseAccessService courseAccessService;
    private final UserAccountService userAccountService;

    public MessageService(
            JdbcTemplate jdbcTemplate,
            CourseAccessService courseAccessService,
            UserAccountService userAccountService) {
        this.jdbcTemplate = jdbcTemplate;
        this.courseAccessService = courseAccessService;
        this.userAccountService = userAccountService;
    }

    /**
     * 分页查询课程留言：只对主留言分页，每条主留言内嵌按创建时间升序排列的一层回复。
     */
    public PageResponse<MessageData> listMessages(
            UserPrincipal principal, long courseId, int page, int size) {
        validatePage(page, size);
        if (courseId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "courseId 必须是正整数");
        }
        CourseAccessDecision access = evaluate(principal, courseId);
        if (!access.courseExists() || !access.canView()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, MESSAGE_NOT_VISIBLE);
        }
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM message WHERE course_id = ? AND parent_id IS NULL",
                Long.class, courseId);
        List<MessageRow> rootRows = jdbcTemplate.query("""
                SELECT id, course_id, parent_id, author_id, content, created_at
                FROM message
                WHERE course_id = ? AND parent_id IS NULL
                ORDER BY created_at DESC, id DESC
                LIMIT ? OFFSET ?
                """, (rs, rowNum) -> mapRow(rs), courseId, size, (page - 1) * size);
        Map<Long, List<MessageRow>> repliesByParent = loadReplyRows(courseId, rootRows);
        Map<Long, String> displayNames = loadDisplayNames(rootRows, repliesByParent);
        List<MessageData> records = rootRows.stream()
                .map(root -> toData(root, displayNames,
                        repliesByParent.getOrDefault(root.id(), List.of())))
                .toList();
        return new PageResponse<>(records, total == null ? 0 : total, page, size);
    }

    /**
     * 发表主留言（parentId 为空）或回复（parentId 为同课程主留言 ID）。
     */
    @Transactional
    public MessageData createMessage(UserPrincipal principal, MessageCreateRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "请求体不能为空");
        }
        if (request.courseId() == null || request.courseId() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "courseId 必须是正整数");
        }
        long courseId = request.courseId();
        String content = normalizeContent(request.content());
        CourseAccessDecision access = evaluate(principal, courseId);
        if (!access.courseExists() || !access.canView()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, MESSAGE_NOT_VISIBLE);
        }
        Long parentId = request.parentId();
        if (parentId != null) {
            if (parentId <= 0) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "parentId 必须是正整数");
            }
            MessageRow parent = findRow(parentId);
            if (parent == null || parent.courseId() != courseId) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, REPLY_TARGET_INVALID);
            }
            if (parent.parentId() != null) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "仅支持回复主留言，不支持多级回复");
            }
        }
        java.time.LocalDateTime now = CourseJdbcSupport.now();
        long messageId = CourseJdbcSupport.insert(jdbcTemplate, """
                INSERT INTO message (
                    course_id, parent_id, author_id, content,
                    created_at, updated_at, created_by, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, courseId, parentId, principal.id(), content, now, now, principal.id(), principal.id());
        MessageRow saved = loadRow(messageId);
        return toData(saved, Map.of(principal.id(), authorDisplayName(principal)), List.of());
    }

    /**
     * 删除留言。作者本人可删；课程管理者可删本课程任意留言；其余可见用户返回 403/40301。
     * 删除主留言时数据库外键级联删除其回复。
     */
    @Transactional
    public MessageDeleteData deleteMessage(UserPrincipal principal, long messageId) {
        MessageRow existing = loadRow(messageId);
        CourseAccessDecision access = evaluate(principal, existing.courseId());
        if (!access.courseExists() || !access.canView()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, MESSAGE_NOT_VISIBLE);
        }
        boolean isAuthor = existing.authorId() == principal.id();
        if (!isAuthor && !access.canManageCourse()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "只有留言作者或课程管理者可以删除该留言");
        }
        jdbcTemplate.update("DELETE FROM message WHERE id = ?", messageId);
        return new MessageDeleteData(messageId, true);
    }

    private Map<Long, List<MessageRow>> loadReplyRows(long courseId, List<MessageRow> rootRows) {
        if (rootRows.isEmpty()) {
            return Map.of();
        }
        List<Long> parentIds = rootRows.stream().map(MessageRow::id).toList();
        String placeholders = String.join(", ", Collections.nCopies(parentIds.size(), "?"));
        List<Object> args = new ArrayList<>();
        args.add(courseId);
        args.addAll(parentIds);
        List<MessageRow> replyRows = jdbcTemplate.query(
                "SELECT id, course_id, parent_id, author_id, content, created_at FROM message"
                        + " WHERE course_id = ? AND parent_id IN (" + placeholders + ")"
                        + " ORDER BY created_at ASC, id ASC",
                (rs, rowNum) -> mapRow(rs), args.toArray());
        Map<Long, List<MessageRow>> grouped = new HashMap<>();
        for (MessageRow reply : replyRows) {
            grouped.computeIfAbsent(reply.parentId(), key -> new ArrayList<>()).add(reply);
        }
        return grouped;
    }

    private Map<Long, String> loadDisplayNames(
            List<MessageRow> rootRows, Map<Long, List<MessageRow>> repliesByParent) {
        Set<Long> authorIds = new LinkedHashSet<>();
        for (MessageRow root : rootRows) {
            authorIds.add(root.authorId());
            for (MessageRow reply : repliesByParent.getOrDefault(root.id(), List.of())) {
                authorIds.add(reply.authorId());
            }
        }
        Map<Long, String> names = new HashMap<>();
        if (authorIds.isEmpty()) {
            return names;
        }
        for (UserAccountLookup account : userAccountService.findAccountsByIds(authorIds)) {
            String displayName = account.displayName();
            names.put(account.id(), displayName == null || displayName.isBlank()
                    ? account.username()
                    : displayName);
        }
        return names;
    }

    private MessageData toData(
            MessageRow row, Map<Long, String> displayNames, List<MessageRow> replyRows) {
        List<MessageData> replies = replyRows.stream()
                .map(reply -> toData(reply, displayNames, List.of()))
                .toList();
        return new MessageData(
                row.id(),
                row.courseId(),
                row.authorId(),
                displayNames.getOrDefault(row.authorId(), "用户 #" + row.authorId()),
                row.content(),
                row.parentId(),
                row.createdAt(),
                replies);
    }

    private MessageRow findRow(long messageId) {
        List<MessageRow> rows = jdbcTemplate.query(
                "SELECT id, course_id, parent_id, author_id, content, created_at"
                        + " FROM message WHERE id = ?",
                (rs, rowNum) -> mapRow(rs), messageId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private MessageRow loadRow(long messageId) {
        MessageRow row = findRow(messageId);
        if (row == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, MESSAGE_NOT_VISIBLE);
        }
        return row;
    }

    private MessageRow mapRow(ResultSet rs) throws SQLException {
        return new MessageRow(
                rs.getLong("id"),
                rs.getLong("course_id"),
                rs.getObject("parent_id", Long.class),
                rs.getLong("author_id"),
                rs.getString("content"),
                CourseJdbcSupport.toOffset(rs.getTimestamp("created_at")));
    }

    private CourseAccessDecision evaluate(UserPrincipal principal, long courseId) {
        return courseAccessService.evaluate(courseId,
                new CourseAccessActor(principal.id(), principal.roles()));
    }

    private static String normalizeContent(String raw) {
        String value = raw == null ? "" : raw.strip();
        if (value.isEmpty() || value.length() > MAX_CONTENT_LENGTH) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "留言内容不能为空且不超过 1000 个字符");
        }
        return value;
    }

    private static String authorDisplayName(UserPrincipal principal) {
        String displayName = principal.displayName();
        if (displayName != null && !displayName.isBlank()) {
            return displayName;
        }
        return principal.username();
    }

    private static void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "page 必须大于等于 1，size 必须在 1–100 之间");
        }
    }

    private record MessageRow(
            long id,
            long courseId,
            Long parentId,
            long authorId,
            String content,
            OffsetDateTime createdAt) {
    }
}
