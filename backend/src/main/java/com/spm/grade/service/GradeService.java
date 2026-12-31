package com.spm.grade.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.PageResponse;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.course.service.CourseAccessService;
import com.spm.exam.dto.PaperDtos.PaperQuestionOptionSnapshot;
import com.spm.exam.service.ExamAccessService;
import com.spm.exam.service.ExamAccessService.ExamContext;
import com.spm.grade.dto.GradeDtos.AttemptReviewData;
import com.spm.grade.dto.GradeDtos.AttemptSummary;
import com.spm.grade.dto.GradeDtos.GradeShortAnswerRequest;
import com.spm.grade.dto.GradeDtos.PublishGradesRequest;
import com.spm.grade.dto.GradeDtos.PublishGradesResult;
import com.spm.grade.dto.GradeDtos.ReviewAnswerData;
import com.spm.grade.dto.GradeDtos.ShortAnswerGradeResult;
import com.spm.grade.dto.GradeDtos.StudentGradeData;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class GradeService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final JdbcTemplate jdbcTemplate;
    private final ExamAccessService accessService;
    private final CourseAccessService courseAccessService;
    private final ObjectMapper objectMapper;

    public GradeService(
            JdbcTemplate jdbcTemplate,
            ExamAccessService accessService,
            CourseAccessService courseAccessService,
            ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.accessService = accessService;
        this.courseAccessService = courseAccessService;
        this.objectMapper = objectMapper;
    }

    public PageResponse<AttemptSummary> listExamAttempts(
            UserPrincipal principal,
            long examId,
            String rawGradeStatus,
            int page,
            int size) {
        accessService.requireExamManage(principal, examId);
        validatePage(page, size);
        String gradeStatus = normalizeGradeStatus(rawGradeStatus);
        Long total = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM exam_attempt a JOIN grade g ON g.attempt_id = a.id
                WHERE a.exam_id = ? AND a.status = 'SUBMITTED'
                  AND (? IS NULL OR g.status = ?)
                """, Long.class, examId, gradeStatus, gradeStatus);
        List<AttemptSummary> rows = jdbcTemplate.query("""
                SELECT a.id AS attempt_id, a.exam_id, a.student_id, u.username, u.display_name,
                       a.submitted_at, g.status AS grade_status, g.objective_score,
                       g.subjective_score, g.total_score, g.published_at
                FROM exam_attempt a
                JOIN sys_user u ON u.id = a.student_id
                JOIN grade g ON g.attempt_id = a.id
                WHERE a.exam_id = ? AND a.status = 'SUBMITTED'
                  AND (? IS NULL OR g.status = ?)
                ORDER BY a.submitted_at ASC, a.id ASC LIMIT ? OFFSET ?
                """, (rs, rowNum) -> new AttemptSummary(
                rs.getLong("attempt_id"), rs.getLong("exam_id"), rs.getLong("student_id"),
                rs.getString("username"), rs.getString("display_name"),
                toOffset(rs.getTimestamp("submitted_at")), rs.getString("grade_status"),
                rs.getBigDecimal("objective_score"), rs.getBigDecimal("subjective_score"),
                rs.getBigDecimal("total_score"), toOffset(rs.getTimestamp("published_at"))),
                examId, gradeStatus, gradeStatus, size, (page - 1) * size);
        return new PageResponse<>(rows, total == null ? 0 : total, page, size);
    }

    public AttemptReviewData reviewAttempt(UserPrincipal principal, long attemptId) {
        AttemptBase base = loadAttemptBase(attemptId);
        accessService.requireExamManage(principal, base.examId());
        List<ReviewAnswerData> answers = jdbcTemplate.query("""
                SELECT aa.*, pq.question_type, pq.choice_mode, pq.stem_snapshot,
                       pq.reference_answer_snapshot, pq.options_snapshot, pq.score AS full_score,
                       pq.sort_order
                FROM attempt_answer aa
                JOIN paper_question pq ON pq.id = aa.paper_question_id
                WHERE aa.attempt_id = ?
                ORDER BY pq.sort_order ASC, aa.id ASC
                """, (rs, rowNum) -> {
            String type = rs.getString("question_type");
            List<PaperQuestionOptionSnapshot> options = List.of();
            List<String> selected = null;
            Boolean isCorrect = null;
            if ("CHOICE".equals(type)) {
                options = parseOptions(rs.getString("options_snapshot"));
                selected = parseStringList(rs.getString("selected_option_keys"));
                Set<String> selectedSet = new HashSet<>(selected);
                Set<String> correctSet = options.stream().filter(PaperQuestionOptionSnapshot::isCorrect)
                        .map(PaperQuestionOptionSnapshot::optionKey).collect(Collectors.toSet());
                isCorrect = selectedSet.equals(correctSet);
            }
            return new ReviewAnswerData(
                    rs.getLong("id"), rs.getLong("paper_question_id"), type,
                    rs.getString("choice_mode"), rs.getString("stem_snapshot"),
                    rs.getBigDecimal("full_score"), options, selected, rs.getString("answer_text"),
                    isCorrect, rs.getString("reference_answer_snapshot"),
                    rs.getString("grading_status"), rs.getBigDecimal("awarded_score"),
                    rs.getString("teacher_comment"), (Long) rs.getObject("graded_by"),
                    toOffset(rs.getTimestamp("graded_at")));
        }, attemptId);
        return new AttemptReviewData(
                base.attemptId(), base.examId(), base.examTitle(), base.studentId(),
                base.username(), base.displayName(), base.startedAt(), base.submittedAt(),
                base.gradeStatus(), base.objectiveScore(), base.subjectiveScore(),
                base.totalScore(), base.fullScore(), base.publishedAt(), base.publishedBy(), answers);
    }

    @Transactional
    public ShortAnswerGradeResult gradeShortAnswer(
            UserPrincipal principal,
            long attemptId,
            long answerId,
            GradeShortAnswerRequest request) {
        AttemptBase base = loadAttemptBase(attemptId);
        accessService.requireExamManage(principal, base.examId());
        if ("PUBLISHED".equals(base.gradeStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT, "成绩已发布，禁止再改分");
        }
        if (request == null || request.score() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "score 不能为空");
        }
        List<AnswerGradeRow> rows = jdbcTemplate.query("""
                SELECT aa.id, aa.attempt_id, aa.question_type, aa.grading_status,
                       aa.awarded_score, pq.score AS full_score
                FROM attempt_answer aa JOIN paper_question pq ON pq.id = aa.paper_question_id
                WHERE aa.id = ? AND aa.attempt_id = ?
                """, (rs, rowNum) -> new AnswerGradeRow(
                rs.getLong("id"), rs.getLong("attempt_id"), rs.getString("question_type"),
                rs.getString("grading_status"), rs.getBigDecimal("awarded_score"),
                rs.getBigDecimal("full_score")), answerId, attemptId);
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "答案记录不存在或不可见");
        }
        AnswerGradeRow answer = rows.get(0);
        if (!"SHORT_ANSWER".equals(answer.questionType())) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "选择题不接受人工给分");
        }
        BigDecimal score = normalizeGradeScore(request.score(), answer.fullScore());
        boolean alreadyGraded = "MANUALLY_GRADED".equals(answer.gradingStatus());
        if (alreadyGraded && answer.awardedScore().compareTo(score) == 0) {
            return resultFromBase(base, answerId, score, answer.gradingStatus());
        }
        if (alreadyGraded && (request.reason() == null || request.reason().isBlank())) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "改分必须填写 reason");
        }
        if (request.reason() != null && request.reason().length() > 500
                || request.comment() != null && request.comment().length() > 1000) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "改分原因或评语长度超限");
        }
        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE);
        jdbcTemplate.update("""
                UPDATE attempt_answer SET grading_status = 'MANUALLY_GRADED', awarded_score = ?,
                    graded_by = ?, graded_at = ?, teacher_comment = ?, updated_at = ?, updated_by = ?
                WHERE id = ?
                """, score, principal.id(), now, blankToNull(request.comment()), now,
                principal.id(), answerId);
        jdbcTemplate.update("""
                INSERT INTO grading_audit_log (
                    attempt_id, attempt_answer_id, action_type, old_score, new_score,
                    reason, created_at, created_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, attemptId, answerId,
                alreadyGraded ? "SHORT_ANSWER_REGRADED" : "SHORT_ANSWER_GRADED",
                alreadyGraded ? answer.awardedScore() : null, score,
                blankToNull(request.reason()), now, principal.id());

        List<AnswerGradeRow> allShort = jdbcTemplate.query("""
                SELECT aa.id, aa.attempt_id, aa.question_type, aa.grading_status,
                       aa.awarded_score, pq.score AS full_score
                FROM attempt_answer aa JOIN paper_question pq ON pq.id = aa.paper_question_id
                WHERE aa.attempt_id = ? AND aa.question_type = 'SHORT_ANSWER'
                """, (rs, rowNum) -> new AnswerGradeRow(
                rs.getLong("id"), rs.getLong("attempt_id"), rs.getString("question_type"),
                rs.getString("grading_status"), rs.getBigDecimal("awarded_score"),
                rs.getBigDecimal("full_score")), attemptId);
        boolean pending = allShort.stream().anyMatch(row -> !"MANUALLY_GRADED".equals(row.gradingStatus()));
        BigDecimal subjective = pending ? null : allShort.stream()
                .map(AnswerGradeRow::awardedScore).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal total = pending ? null : base.objectiveScore().add(subjective)
                .setScale(2, RoundingMode.UNNECESSARY);
        String gradeStatus = pending ? "PENDING_REVIEW" : "PENDING_PUBLISH";
        jdbcTemplate.update("""
                UPDATE grade SET subjective_score = ?, total_score = ?, status = ?,
                    updated_at = ?, updated_by = ? WHERE attempt_id = ?
                """, subjective, total, gradeStatus, now, principal.id(), attemptId);
        return new ShortAnswerGradeResult(
                attemptId, answerId, score, "MANUALLY_GRADED", gradeStatus,
                base.objectiveScore(), subjective, total);
    }

    @Transactional
    public PublishGradesResult publishGrades(
            UserPrincipal principal,
            long examId,
            PublishGradesRequest request) {
        accessService.requireExamManage(principal, examId);
        List<Long> requested = request == null ? null : request.attemptIds();
        if (requested != null && requested.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "attemptIds 提供时不能为空");
        }
        List<Long> targetIds;
        if (requested == null) {
            targetIds = jdbcTemplate.query("""
                    SELECT a.id FROM exam_attempt a JOIN grade g ON g.attempt_id = a.id
                    WHERE a.exam_id = ? AND g.status = 'PENDING_PUBLISH'
                    ORDER BY a.id
                    """, (rs, rowNum) -> rs.getLong("id"), examId);
            if (targetIds.isEmpty()) {
                throw new BusinessException(ErrorCode.CONFLICT, "没有可发布的待发布成绩");
            }
        } else {
            targetIds = requested.stream().distinct().sorted().toList();
            String placeholders = String.join(",", java.util.Collections.nCopies(targetIds.size(), "?"));
            List<Long> args = new ArrayList<>();
            args.add(examId);
            args.addAll(targetIds);
            Integer valid = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM exam_attempt a JOIN grade g ON g.attempt_id = a.id
                    WHERE a.exam_id = ? AND g.status = 'PENDING_PUBLISH'
                      AND a.id IN (%s)
                    """.formatted(placeholders), Integer.class, args.toArray());
            if (valid == null || valid != targetIds.size()) {
                throw new BusinessException(ErrorCode.CONFLICT, "指定答卷不全部属于该测验或不是待发布状态");
            }
        }
        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE);
        for (Long attemptId : targetIds) {
            BigDecimal total = jdbcTemplate.queryForObject(
                    "SELECT total_score FROM grade WHERE attempt_id = ?", BigDecimal.class, attemptId);
            jdbcTemplate.update("""
                    UPDATE grade SET status = 'PUBLISHED', published_by = ?, published_at = ?,
                        updated_at = ?, updated_by = ? WHERE attempt_id = ?
                    """, principal.id(), now, now, principal.id(), attemptId);
            jdbcTemplate.update("""
                    INSERT INTO grading_audit_log (
                        attempt_id, attempt_answer_id, action_type, old_score, new_score,
                        reason, created_at, created_by
                    ) VALUES (?, NULL, 'GRADE_PUBLISHED', NULL, ?, ?, ?, ?)
                    """, attemptId, total, blankToNull(request == null ? null : request.reason()),
                    now, principal.id());
        }
        return new PublishGradesResult(examId, targetIds.size(), targetIds, toOffset(now));
    }

    public PageResponse<StudentGradeData> listMyGrades(
            UserPrincipal principal,
            int page,
            int size) {
        validatePage(page, size);
        if (!principal.roles().contains("STUDENT")) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "只有学员可以查询本人成绩");
        }
        Long total = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM grade g
                JOIN exam_attempt a ON a.id = g.attempt_id
                JOIN exam e ON e.id = a.exam_id
                WHERE a.student_id = ? AND g.status = 'PUBLISHED'
                """, Long.class, principal.id());
        List<StudentGradeData> rows = jdbcTemplate.query("""
                SELECT g.id AS grade_id, g.attempt_id, e.id AS exam_id, e.title AS exam_title,
                       e.course_id, p.total_score AS full_score, g.objective_score,
                       g.subjective_score, g.total_score, g.status, g.published_at
                FROM grade g
                JOIN exam_attempt a ON a.id = g.attempt_id
                JOIN exam e ON e.id = a.exam_id
                JOIN paper p ON p.id = e.paper_id
                WHERE a.student_id = ? AND g.status = 'PUBLISHED'
                ORDER BY g.published_at DESC, g.id DESC LIMIT ? OFFSET ?
                """, (rs, rowNum) -> {
            long courseId = rs.getLong("course_id");
            return new StudentGradeData(
                    rs.getLong("grade_id"), rs.getLong("attempt_id"), rs.getLong("exam_id"),
                    rs.getString("exam_title"), courseId,
                    courseAccessService.courseTitle(courseId),
                    rs.getBigDecimal("objective_score"), rs.getBigDecimal("subjective_score"),
                    rs.getBigDecimal("total_score"), rs.getBigDecimal("full_score"),
                    rs.getString("status"), toOffset(rs.getTimestamp("published_at")));
        }, principal.id(), size, (page - 1) * size);
        return new PageResponse<>(rows, total == null ? 0 : total, page, size);
    }

    private AttemptBase loadAttemptBase(long attemptId) {
        List<AttemptBase> rows = jdbcTemplate.query("""
                SELECT a.id AS attempt_id, a.exam_id, a.student_id, a.started_at, a.submitted_at,
                       e.title AS exam_title, e.course_id, p.total_score AS full_score,
                       u.username, u.display_name, g.status AS grade_status,
                       g.objective_score, g.subjective_score, g.total_score,
                       g.published_at, g.published_by
                FROM exam_attempt a
                JOIN exam e ON e.id = a.exam_id
                JOIN paper p ON p.id = e.paper_id
                JOIN sys_user u ON u.id = a.student_id
                JOIN grade g ON g.attempt_id = a.id
                WHERE a.id = ? AND a.status = 'SUBMITTED'
                """, (rs, rowNum) -> new AttemptBase(
                rs.getLong("attempt_id"), rs.getLong("exam_id"), rs.getLong("course_id"),
                rs.getString("exam_title"), rs.getLong("student_id"), rs.getString("username"),
                rs.getString("display_name"), toOffset(rs.getTimestamp("started_at")),
                toOffset(rs.getTimestamp("submitted_at")), rs.getString("grade_status"),
                rs.getBigDecimal("objective_score"), rs.getBigDecimal("subjective_score"),
                rs.getBigDecimal("total_score"), rs.getBigDecimal("full_score"),
                toOffset(rs.getTimestamp("published_at")), (Long) rs.getObject("published_by")),
                attemptId);
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "答卷不存在或不可见");
        }
        return rows.get(0);
    }

    private ShortAnswerGradeResult resultFromBase(
            AttemptBase base,
            long answerId,
            BigDecimal score,
            String gradingStatus) {
        return new ShortAnswerGradeResult(
                base.attemptId(), answerId, score, gradingStatus, base.gradeStatus(),
                base.objectiveScore(), base.subjectiveScore(), base.totalScore());
    }

    private static BigDecimal normalizeGradeScore(BigDecimal score, BigDecimal fullScore) {
        if (score == null || score.compareTo(BigDecimal.ZERO) < 0
                || score.compareTo(fullScore) > 0 || score.stripTrailingZeros().scale() > 2) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "score 必须在 [0, 本题满分] 且最多两位小数");
        }
        return score.setScale(2, RoundingMode.UNNECESSARY);
    }

    private String normalizeGradeStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String status = raw.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("PENDING_REVIEW", "PENDING_PUBLISH", "PUBLISHED").contains(status)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "gradeStatus 不合法");
        }
        return status;
    }

    private List<PaperQuestionOptionSnapshot> parseOptions(String value) {
        try {
            return objectMapper.readValue(
                    value, new TypeReference<List<PaperQuestionOptionSnapshot>>() { });
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("无法解析选项快照", exception);
        }
    }

    private List<String> parseStringList(String value) {
        if (value == null) {
            return List.of();
        }
        try {
            return objectMapper.readValue(value, new TypeReference<List<String>>() { });
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("无法解析选项列表", exception);
        }
    }

    private static OffsetDateTime toOffset(Timestamp value) {
        if (value == null) {
            return null;
        }
        LocalDateTime local = value.toLocalDateTime();
        return local.atZone(BUSINESS_ZONE).toOffsetDateTime();
    }

    private static OffsetDateTime toOffset(LocalDateTime value) {
        return value == null ? null : value.atZone(BUSINESS_ZONE).toOffsetDateTime();
    }

    private static void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "分页参数不合法");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private record AttemptBase(
            long attemptId,
            long examId,
            long courseId,
            String examTitle,
            long studentId,
            String username,
            String displayName,
            OffsetDateTime startedAt,
            OffsetDateTime submittedAt,
            String gradeStatus,
            BigDecimal objectiveScore,
            BigDecimal subjectiveScore,
            BigDecimal totalScore,
            BigDecimal fullScore,
            OffsetDateTime publishedAt,
            Long publishedBy) {
    }

    private record AnswerGradeRow(
            long id,
            long attemptId,
            String questionType,
            String gradingStatus,
            BigDecimal awardedScore,
            BigDecimal fullScore) {
    }
}
