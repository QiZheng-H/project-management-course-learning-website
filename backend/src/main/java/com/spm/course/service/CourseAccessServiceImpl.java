package com.spm.course.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

@Service
public class CourseAccessServiceImpl implements CourseAccessService {

    private final JdbcTemplate jdbcTemplate;

    public CourseAccessServiceImpl(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public CourseAccessDecision evaluate(Long courseId, CourseAccessActor actor) {
        if (courseId == null || courseId <= 0 || actor == null) {
            return new CourseAccessDecision(false, false, false, false, false);
        }
        List<CourseState> rows = jdbcTemplate.query(
                "SELECT status FROM course WHERE id = ?",
                (rs, rowNum) -> new CourseState(rs.getString("status")),
                courseId);
        if (rows.isEmpty()) {
            return new CourseAccessDecision(false, false, false, false, false);
        }
        List<String> roles = actor.roleCodes().stream()
                .filter(role -> role != null)
                .map(role -> role.toUpperCase(Locale.ROOT))
                .distinct()
                .toList();
        boolean admin = roles.contains("ADMIN");
        boolean teacher = roles.contains("TEACHER");
        boolean student = roles.contains("STUDENT");
        List<String> teamRoles = actor.userId() == null
                ? List.of()
                : jdbcTemplate.query("""
                        SELECT team_role FROM course_teaching_team
                        WHERE course_id = ? AND user_id = ?
                        """, (rs, rowNum) -> rs.getString("team_role"), courseId, actor.userId());
        boolean canTeach = admin || (teacher && !teamRoles.isEmpty());
        boolean canManageCourse = admin || (teacher && teamRoles.contains("LEAD_TEACHER"));
        boolean enrolled = false;
        if (student && actor.userId() != null) {
            Integer count = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM course_enrollment
                    WHERE course_id = ? AND student_id = ?
                    """, Integer.class, courseId, actor.userId());
            enrolled = count != null && count > 0;
        }
        boolean published = "PUBLISHED".equals(rows.get(0).status());
        boolean canAttempt = student && enrolled && published;
        boolean canView = admin || canTeach || canAttempt;
        return new CourseAccessDecision(true, canManageCourse, canTeach, canView, canAttempt);
    }

    @Override
    public String courseTitle(Long courseId) {
        if (courseId == null || courseId <= 0) {
            return null;
        }
        List<String> rows = jdbcTemplate.query(
                "SELECT title FROM course WHERE id = ?",
                (rs, rowNum) -> rs.getString("title"),
                courseId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private record CourseState(String status) {
    }
}
