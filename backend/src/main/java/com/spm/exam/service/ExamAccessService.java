package com.spm.exam.service;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.course.service.CourseAccessActor;
import com.spm.course.service.CourseAccessDecision;
import com.spm.course.service.CourseAccessService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.List;

@Service
public class ExamAccessService {

    private final JdbcTemplate jdbcTemplate;
    private final CourseAccessService courseAccessService;

    public ExamAccessService(JdbcTemplate jdbcTemplate, CourseAccessService courseAccessService) {
        this.jdbcTemplate = jdbcTemplate;
        this.courseAccessService = courseAccessService;
    }

    public boolean isAdmin(UserPrincipal principal) {
        return principal.roles().contains("ADMIN");
    }

    public void requireRole(UserPrincipal principal, String role) {
        if (!principal.roles().contains(role) && !isAdmin(principal)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "当前角色无权执行该操作");
        }
    }

    public void requireCourseManage(UserPrincipal principal, long courseId) {
        CourseAccessDecision access = evaluateCourseAccess(principal, courseId);
        if (!access.courseExists() || !access.canTeach()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
        }
    }

    public void requireCourseExists(long courseId) {
        CourseAccessDecision access = courseAccessService.evaluate(
                courseId, new CourseAccessActor(null, List.of()));
        if (!access.courseExists()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
        }
    }

    public ExamContext requireExamManage(UserPrincipal principal, long examId) {
        ExamContext context = loadExam(examId);
        requireCourseManage(principal, context.courseId());
        return context;
    }

    public ExamContext loadExam(long examId) {
        List<ExamContext> rows = jdbcTemplate.query("""
                SELECT e.id, e.course_id, e.paper_id, e.title, e.description, e.start_at, e.end_at,
                       e.duration_minutes, e.status, e.created_by
                FROM exam e
                WHERE e.id = ?
                """, (rs, rowNum) -> new ExamContext(
                rs.getLong("id"),
                rs.getLong("course_id"),
                rs.getLong("paper_id"),
                rs.getString("title"),
                rs.getString("description"),
                ExamJdbcSupport.toOffset(rs.getTimestamp("start_at")),
                ExamJdbcSupport.toOffset(rs.getTimestamp("end_at")),
                (Integer) rs.getObject("duration_minutes"),
                rs.getString("status"),
                (Long) rs.getObject("created_by")
        ), examId);
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "测验不存在");
        }
        return rows.get(0);
    }

    public void requireStudentEnrollment(UserPrincipal principal, long courseId) {
        if (!principal.roles().contains("STUDENT")) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "只有学员可以参加在线测验");
        }
        CourseAccessDecision access = evaluateCourseAccess(principal, courseId);
        if (!access.courseExists() || !access.canAttempt()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
        }
    }

    public CourseAccessDecision evaluateExamCourse(UserPrincipal principal, long examId) {
        ExamContext context = loadExam(examId);
        return evaluateCourseAccess(principal, context.courseId());
    }

    public CourseAccessDecision evaluateCourseAccess(UserPrincipal principal, long courseId) {
        return courseAccessService.evaluate(
                courseId, new CourseAccessActor(principal.id(), principal.roles()));
    }

    public record ExamContext(
            long id,
            long courseId,
            long paperId,
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Integer durationMinutes,
            String status,
            Long createdBy) {
    }
}
