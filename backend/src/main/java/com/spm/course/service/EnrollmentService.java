package com.spm.course.service;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.PageResponse;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.course.dto.CourseDtos.CourseSummaryData;
import com.spm.course.dto.CourseDtos.EnrollmentCreateRequest;
import com.spm.course.dto.CourseDtos.EnrollmentData;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 学员选课与“我的选课”。退选课已裁剪，因此这里只提供有效选课的新增和本人查询。
 */
@Service
public class EnrollmentService {

    private final JdbcTemplate jdbcTemplate;

    public EnrollmentService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public EnrollmentData createEnrollment(UserPrincipal principal, EnrollmentCreateRequest request) {
        if (request == null || request.courseId() == null || request.courseId() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "courseId 必须是正整数");
        }
        List<String> statuses = jdbcTemplate.query(
                "SELECT status FROM course WHERE id = ?",
                (rs, rowNum) -> rs.getString("status"), request.courseId());
        if (statuses.isEmpty() || !"PUBLISHED".equals(statuses.get(0))) {
            // 未发布/已归档课程与不存在课程统一按不可见处理，避免向学员泄露草稿课程。
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
        }
        Integer duplicate = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM course_enrollment WHERE course_id = ? AND student_id = ?",
                Integer.class, request.courseId(), principal.id());
        if (duplicate != null && duplicate > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "已选择该课程，请勿重复选课");
        }
        LocalDateTime now = CourseJdbcSupport.now();
        long enrollmentId;
        try {
            enrollmentId = CourseJdbcSupport.insert(jdbcTemplate, """
                    INSERT INTO course_enrollment (
                        course_id, student_id, enrolled_at, created_at, updated_at,
                        created_by, updated_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, request.courseId(), principal.id(), now, now, now, principal.id(), principal.id());
        } catch (DuplicateKeyException exception) {
            // UNIQUE(course_id, student_id) 处理并发重复选课。
            throw new BusinessException(ErrorCode.CONFLICT, "已选择该课程，请勿重复选课");
        }
        return loadEnrollment(enrollmentId);
    }

    public PageResponse<EnrollmentData> listMyEnrollments(UserPrincipal principal, int page, int size) {
        validatePage(page, size);
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM course_enrollment WHERE student_id = ?",
                Long.class, principal.id());
        List<EnrollmentData> records = jdbcTemplate.query("""
                SELECT ce.id AS enrollment_id, ce.student_id, ce.enrolled_at,
                       c.id AS course_id, c.course_code, c.title AS course_title, c.summary,
                       c.status AS course_status, c.created_at AS course_created_at,
                       c.updated_at AS course_updated_at
                FROM course_enrollment ce
                JOIN course c ON c.id = ce.course_id
                WHERE ce.student_id = ?
                ORDER BY ce.enrolled_at DESC, ce.id DESC
                LIMIT ? OFFSET ?
                """, (rs, rowNum) -> {
            CourseSummaryData summary = new CourseSummaryData(
                    rs.getLong("course_id"),
                    rs.getString("course_code"),
                    rs.getString("course_title"),
                    rs.getString("summary"),
                    rs.getString("course_status"),
                    CourseJdbcSupport.toOffset(rs.getTimestamp("course_created_at")),
                    CourseJdbcSupport.toOffset(rs.getTimestamp("course_updated_at")));
            return new EnrollmentData(
                    rs.getLong("enrollment_id"),
                    rs.getLong("course_id"),
                    rs.getLong("student_id"),
                    CourseJdbcSupport.toOffset(rs.getTimestamp("enrolled_at")),
                    summary);
        }, principal.id(), size, (page - 1) * size);
        return new PageResponse<>(records, total == null ? 0 : total, page, size);
    }

    private EnrollmentData loadEnrollment(long enrollmentId) {
        List<EnrollmentData> rows = jdbcTemplate.query("""
                SELECT ce.id AS enrollment_id, ce.student_id, ce.enrolled_at,
                       c.id AS course_id, c.course_code, c.title AS course_title, c.summary,
                       c.status AS course_status, c.created_at AS course_created_at,
                       c.updated_at AS course_updated_at
                FROM course_enrollment ce
                JOIN course c ON c.id = ce.course_id
                WHERE ce.id = ?
                """, (rs, rowNum) -> {
            CourseSummaryData summary = new CourseSummaryData(
                    rs.getLong("course_id"),
                    rs.getString("course_code"),
                    rs.getString("course_title"),
                    rs.getString("summary"),
                    rs.getString("course_status"),
                    CourseJdbcSupport.toOffset(rs.getTimestamp("course_created_at")),
                    CourseJdbcSupport.toOffset(rs.getTimestamp("course_updated_at")));
            return new EnrollmentData(
                    rs.getLong("enrollment_id"),
                    rs.getLong("course_id"),
                    rs.getLong("student_id"),
                    CourseJdbcSupport.toOffset(rs.getTimestamp("enrolled_at")),
                    summary);
        }, enrollmentId);
        if (rows.isEmpty()) {
            throw new IllegalStateException("新建选课记录不存在: " + enrollmentId);
        }
        return rows.get(0);
    }

    private static void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "page 必须大于等于 1，size 必须在 1–100 之间");
        }
    }
}
