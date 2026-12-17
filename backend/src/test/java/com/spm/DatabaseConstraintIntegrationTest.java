package com.spm;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 在内存 H2 上验证 V1 迁移不仅可执行，而且确实拒绝“简答题自动给分”等错误数据。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DatabaseConstraintIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void migrationCreatesExactlyTheNineteenBusinessTablesAndFlywayHistory() {
        List<String> tables = jdbcTemplate.queryForList(
                """
                SELECT LOWER(TABLE_NAME)
                FROM INFORMATION_SCHEMA.TABLES
                WHERE TABLE_SCHEMA = 'PUBLIC' AND TABLE_TYPE = 'BASE TABLE'
                """,
                String.class);

        assertThat(tables).containsExactlyInAnyOrder(
                "sys_user", "sys_role", "sys_user_role",
                "course", "course_chapter", "course_teaching_team", "course_enrollment",
                "question_import_batch", "question_import_error", "question", "question_option",
                "paper", "paper_ratio_rule", "paper_question",
                "exam", "exam_attempt", "attempt_answer", "grade", "grading_audit_log",
                "flyway_schema_history");
        assertThat(tables).noneMatch(table -> table.contains("resource") || table.contains("preview")
                || table.contains("final") || table.contains("warning") || table.contains("weighted"));
    }

    @Test
    void databaseRejectsAutoGradingShortAnswerAndEnforcesGradePublicationFields() {
        Long studentId = jdbcTemplate.queryForObject(
                "SELECT id FROM sys_user WHERE username = 'student01'", Long.class);
        Long teacherId = jdbcTemplate.queryForObject(
                "SELECT id FROM sys_user WHERE username = 'teacher01'", Long.class);
        assertThat(studentId).isNotNull();
        assertThat(teacherId).isNotNull();

        long courseId = insert("INSERT INTO course (course_code, title) VALUES (?, ?)",
                "DB-CONSTRAINT-01", "数据库约束测试课程");
        long choiceQuestionId = insert("""
                INSERT INTO question (course_id, question_type, choice_mode, stem, default_score)
                VALUES (?, 'CHOICE', 'SINGLE', ?, ?)
                """, courseId, "选择题约束测试", 2.00);
        jdbcTemplate.update("""
                INSERT INTO question_option (question_id, option_key, option_text, is_correct, sort_order)
                VALUES (?, 'A', '正确选项', TRUE, 0)
                """, choiceQuestionId);
        long shortAnswerQuestionId = insert("""
                INSERT INTO question (course_id, question_type, stem, reference_answer, default_score)
                VALUES (?, 'SHORT_ANSWER', ?, ?, ?)
                """, courseId, "简述范围基准的组成。", "范围说明书、WBS 与 WBS 字典。", 20.00);

        long paperId = insert("INSERT INTO paper (course_id, title, total_score) VALUES (?, ?, ?)",
                courseId, "数据库约束测试试卷", 22.00);
        long choicePaperQuestionId = insert("""
                INSERT INTO paper_question
                    (paper_id, question_id, question_type, choice_mode, stem_snapshot, options_snapshot, score, sort_order)
                VALUES (?, ?, 'CHOICE', 'SINGLE', ?, ?, ?, 0)
                """, paperId, choiceQuestionId, "选择题约束测试", "[{\"key\":\"A\",\"correct\":true}]", 2.00);
        long shortPaperQuestionId = insert("""
                INSERT INTO paper_question
                    (paper_id, question_id, question_type, stem_snapshot, reference_answer_snapshot, score, sort_order)
                VALUES (?, ?, 'SHORT_ANSWER', ?, ?, ?, 1)
                """, paperId, shortAnswerQuestionId, "简述范围基准的组成。", "范围说明书、WBS 与 WBS 字典。", 20.00);

        long examId = insert("INSERT INTO exam (course_id, paper_id, title, status) VALUES (?, ?, ?, 'ACTIVE')",
                courseId, paperId, "数据库约束测试小测");
        long attemptId = insert("""
                INSERT INTO exam_attempt (exam_id, student_id, status, submitted_at)
                VALUES (?, ?, 'SUBMITTED', CURRENT_TIMESTAMP)
                """, examId, studentId);

        // 简答题写入 AUTO_GRADED（哪怕带了分值/批改人）必须被数据库 CHECK 拒绝。
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO attempt_answer
                    (attempt_id, paper_question_id, question_type, answer_text, grading_status, awarded_score)
                VALUES (?, ?, 'SHORT_ANSWER', ?, 'AUTO_GRADED', ?)
                """, attemptId, shortPaperQuestionId, "系统不应自动批改", 20.00))
                .isInstanceOf(DataIntegrityViolationException.class);

        // 简答题未批改：分值、批改人、批改时间必须全为空；选择题自动评分必须带分值。
        long pendingShortAnswerId = insert("""
                INSERT INTO attempt_answer
                    (attempt_id, paper_question_id, question_type, answer_text, grading_status)
                VALUES (?, ?, 'SHORT_ANSWER', ?, 'PENDING_REVIEW')
                """, attemptId, shortPaperQuestionId, "范围说明书、WBS 与 WBS 字典。");
        jdbcTemplate.update("""
                INSERT INTO attempt_answer
                    (attempt_id, paper_question_id, question_type, selected_option_keys, grading_status, awarded_score)
                VALUES (?, ?, 'CHOICE', ?, 'AUTO_GRADED', ?)
                """, attemptId, choicePaperQuestionId, "[\"A\"]", 2.00);

        long gradeId = insert("""
                INSERT INTO grade (attempt_id, objective_score, status)
                VALUES (?, ?, 'PENDING_REVIEW')
                """, attemptId, 2.00);

        // 待批改简答题未完成时，不能伪造已发布状态：发布人/发布时间与总分必须一致。
        assertThatThrownBy(() -> jdbcTemplate.update("""
                UPDATE grade SET status = 'PUBLISHED', subjective_score = 20.00, total_score = 22.00
                WHERE id = ?
                """, gradeId))
                .isInstanceOf(DataIntegrityViolationException.class);

        // 合法流程：教师人工批改简答题 -> 成绩待发布 -> 教师确认发布。
        jdbcTemplate.update("""
                UPDATE attempt_answer
                SET grading_status = 'MANUALLY_GRADED', awarded_score = 18.00,
                    graded_by = ?, graded_at = CURRENT_TIMESTAMP, teacher_comment = ?
                WHERE id = ?
                """, teacherId, "要点完整。", pendingShortAnswerId);
        jdbcTemplate.update("""
                UPDATE grade SET status = 'PENDING_PUBLISH', subjective_score = 18.00, total_score = 20.00
                WHERE id = ?
                """, gradeId);
        jdbcTemplate.update("""
                UPDATE grade SET status = 'PUBLISHED', published_by = ?, published_at = CURRENT_TIMESTAMP
                WHERE id = ?
                """, teacherId, gradeId);

        String status = jdbcTemplate.queryForObject("SELECT status FROM grade WHERE id = ?", String.class, gradeId);
        assertThat(status).isEqualTo("PUBLISHED");
    }

    private long insert(String sql, Object... args) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int index = 0; index < args.length; index++) {
                statement.setObject(index + 1, args[index]);
            }
            return statement;
        }, keyHolder);
        // H2 的 RETURN_GENERATED_KEYS 会同时返回带默认值的审计列，因此按列名取 ID。
        var keys = keyHolder.getKeys();
        Object id = keys == null ? null : (keys.containsKey("ID") ? keys.get("ID") : keys.get("id"));
        assertThat(id).as("H2 自增主键生成失败: %s", sql).isInstanceOf(Number.class);
        return ((Number) id).longValue();
    }
}
