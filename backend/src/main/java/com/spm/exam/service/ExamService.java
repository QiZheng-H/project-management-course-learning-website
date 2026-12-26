package com.spm.exam.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.PageResponse;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.course.service.CourseAccessDecision;
import com.spm.exam.dto.ExamDtos.AnswerSubmission;
import com.spm.exam.dto.ExamDtos.AttemptData;
import com.spm.exam.dto.ExamDtos.AttemptSubmitResult;
import com.spm.exam.dto.ExamDtos.ExamCreateRequest;
import com.spm.exam.dto.ExamDtos.ExamData;
import com.spm.exam.dto.ExamDtos.ExamStatusUpdateRequest;
import com.spm.exam.dto.ExamDtos.StudentQuestionData;
import com.spm.exam.dto.ExamDtos.StudentQuestionOption;
import com.spm.exam.dto.ExamDtos.SubmitAttemptRequest;
import com.spm.exam.dto.PaperDtos.PaperQuestionOptionSnapshot;
import com.spm.exam.service.ExamAccessService.ExamContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class ExamService {

    private final JdbcTemplate jdbcTemplate;
    private final ExamAccessService accessService;
    private final ObjectMapper objectMapper;

    public ExamService(JdbcTemplate jdbcTemplate, ExamAccessService accessService, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.accessService = accessService;
        this.objectMapper = objectMapper;
    }

    public PageResponse<ExamData> listExams(
            UserPrincipal principal,
            Long courseId,
            String rawStatus,
            int page,
            int size) {
        validatePage(page, size);
        String status = normalizeExamStatus(rawStatus, false);
        boolean student = principal.roles().contains("STUDENT");
        if (student) {
            status = "ACTIVE";
        }
        if (courseId != null) {
            if (student) {
                accessService.requireStudentEnrollment(principal, courseId);
            } else {
                accessService.requireCourseManage(principal, courseId);
            }
        }
        List<ExamRow> rows = jdbcTemplate.query("""
                SELECT e.*, p.total_score AS full_score,
                       (SELECT COUNT(*) FROM paper_question pq WHERE pq.paper_id = e.paper_id) AS question_count
                FROM exam e JOIN paper p ON p.id = e.paper_id
                WHERE (? IS NULL OR e.course_id = ?)
                  AND (? IS NULL OR e.status = ?)
                ORDER BY CASE WHEN e.start_at IS NULL THEN 1 ELSE 0 END, e.start_at DESC, e.id DESC
                """, (rs, rowNum) -> mapExamRow(rs), courseId, courseId, status, status);
        boolean admin = accessService.isAdmin(principal);
        List<ExamRow> visible = new ArrayList<>();
        for (ExamRow row : rows) {
            if (courseId == null && !admin) {
                CourseAccessDecision access = accessService.evaluateCourseAccess(principal, row.courseId());
                boolean allowed = student ? access.canAttempt() : access.canTeach();
                if (!allowed) {
                    continue;
                }
            }
            visible.add(row);
        }
        int from = Math.min((page - 1) * size, visible.size());
        int to = Math.min(from + size, visible.size());
        List<ExamData> records = visible.subList(from, to).stream().map(this::toExamData).toList();
        return new PageResponse<>(records, visible.size(), page, size);
    }

    @Transactional
    public ExamData createExam(UserPrincipal principal, ExamCreateRequest request) {
        if (request == null || request.courseId() == null || request.paperId() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "courseId 与 paperId 不能为空");
        }
        accessService.requireCourseManage(principal, request.courseId());
        if (request.title() == null || request.title().isBlank() || request.title().trim().length() > 200) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "测验标题不能为空且不超过 200 字");
        }
        if (request.startAt() != null && request.endAt() != null
                && !request.startAt().isBefore(request.endAt())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "startAt 必须早于 endAt");
        }
        if (request.durationMinutes() != null
                && (request.durationMinutes() < 1 || request.durationMinutes() > 600)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "durationMinutes 必须在 1–600 之间");
        }
        List<Long> paperCourses = jdbcTemplate.query(
                "SELECT course_id FROM paper WHERE id = ?",
                (rs, rowNum) -> rs.getLong("course_id"), request.paperId());
        if (paperCourses.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "试卷不存在");
        }
        if (!paperCourses.get(0).equals(request.courseId())) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "试卷与测验不属于同一课程");
        }
        LocalDateTime now = ExamJdbcSupport.now();
        long examId = ExamJdbcSupport.insert(jdbcTemplate, """
                INSERT INTO exam (
                    course_id, paper_id, title, description, start_at, end_at,
                    duration_minutes, status, created_at, updated_at, created_by, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?, ?, ?)
                """, request.courseId(), request.paperId(), request.title().trim(),
                blankToNull(request.description()),
                ExamJdbcSupport.toTimestamp(request.startAt()),
                ExamJdbcSupport.toTimestamp(request.endAt()),
                request.durationMinutes(), now, now, principal.id(), principal.id());
        return loadExamData(examId);
    }

    @Transactional
    public ExamData updateExamStatus(
            UserPrincipal principal,
            long examId,
            ExamStatusUpdateRequest request) {
        accessService.requireExamManage(principal, examId);
        String target = normalizeExamStatus(request == null ? null : request.status(), true);
        ExamContext exam = accessService.loadExam(examId);
        boolean allowed = ("DRAFT".equals(exam.status()) && "ACTIVE".equals(target))
                || ("ACTIVE".equals(exam.status()) && "CLOSED".equals(target));
        if (!allowed) {
            throw new BusinessException(ErrorCode.CONFLICT, "非法测验状态迁移");
        }
        LocalDateTime now = ExamJdbcSupport.now();
        jdbcTemplate.update(
                "UPDATE exam SET status = ?, updated_at = ?, updated_by = ? WHERE id = ?",
                target, now, principal.id(), examId);
        return loadExamData(examId);
    }

    @Transactional
    public AttemptData startOrResumeAttempt(UserPrincipal principal, long examId) {
        ExamContext exam = accessService.loadExam(examId);
        accessService.requireStudentEnrollment(principal, exam.courseId());
        List<AttemptRow> existing = findAttempt(examId, principal.id());
        if (!existing.isEmpty() && "SUBMITTED".equals(existing.get(0).status())) {
            return toAttemptData(existing.get(0), exam);
        }
        if (!"ACTIVE".equals(exam.status())) {
            throw new BusinessException(ErrorCode.CONFLICT, "测验未发布或已关闭");
        }
        OffsetDateTime now = OffsetDateTime.now(ExamJdbcSupport.BUSINESS_ZONE);
        if (exam.startAt() != null && now.isBefore(exam.startAt())
                || exam.endAt() != null && now.isAfter(exam.endAt())) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "当前不在允许作答时间内");
        }
        if (existing.isEmpty()) {
            LocalDateTime localNow = ExamJdbcSupport.now();
            try {
                long attemptId = ExamJdbcSupport.insert(jdbcTemplate, """
                        INSERT INTO exam_attempt (
                            exam_id, student_id, status, started_at,
                            created_at, updated_at, created_by, updated_by
                        ) VALUES (?, ?, 'IN_PROGRESS', ?, ?, ?, ?, ?)
                        """, examId, principal.id(), localNow, localNow, localNow,
                        principal.id(), principal.id());
                existing = findAttempt(examId, principal.id());
                if (existing.isEmpty() || existing.get(0).id() != attemptId) {
                    existing = findAttempt(examId, principal.id());
                }
            } catch (DuplicateKeyException exception) {
                existing = findAttempt(examId, principal.id());
            }
        }
        return toAttemptData(existing.get(0), exam);
    }

    @Transactional
    public AttemptSubmitResult submitAttempt(
            UserPrincipal principal,
            long attemptId,
            SubmitAttemptRequest request) {
        AttemptRow attempt = requireAttempt(attemptId);
        if (attempt.studentId() != principal.id()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "答卷不存在或不可见");
        }
        if ("SUBMITTED".equals(attempt.status())) {
            return new AttemptSubmitResult(
                    attempt.id(), "SUBMITTED", ExamJdbcSupport.toOffset(attempt.submittedAt()));
        }
        if (request == null || request.answers() == null || request.answers().size() > 200) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "answers 不能为空且最多 200 项");
        }
        List<PaperQuestionSnapshot> questions = loadPaperQuestions(attempt.examId());
        Map<Long, PaperQuestionSnapshot> questionMap = new LinkedHashMap<>();
        questions.forEach(question -> questionMap.put(question.id(), question));
        Map<Long, AnswerSubmission> answerMap = new HashMap<>();
        for (AnswerSubmission answer : request.answers()) {
            if (answer == null || answer.paperQuestionId() == null
                    || !questionMap.containsKey(answer.paperQuestionId())) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "作答包含不属于该测验的题目");
            }
            if (answerMap.put(answer.paperQuestionId(), answer) != null) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "paperQuestionId 不得重复");
            }
        }
        BigDecimal objective = BigDecimal.ZERO.setScale(2);
        boolean hasShortAnswer = false;
        LocalDateTime now = ExamJdbcSupport.now();
        for (PaperQuestionSnapshot question : questions) {
            AnswerSubmission submission = answerMap.get(question.id());
            if ("CHOICE".equals(question.type())) {
                List<String> selected = submission == null || submission.selectedOptionKeys() == null
                        ? List.of() : submission.selectedOptionKeys().stream()
                        .map(key -> key == null ? "" : key.trim().toUpperCase(Locale.ROOT)).toList();
                if (submission != null && submission.answerText() != null) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                            "选择题不得提交 answerText");
                }
                if (submission != null && submission.selectedOptionKeys() == null) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                            "选择题必须提交 selectedOptionKeys 数组");
                }
                if (new HashSet<>(selected).size() != selected.size()) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "selectedOptionKeys 不得重复");
                }
                Set<String> optionKeys = question.options().stream()
                        .map(PaperQuestionOptionSnapshot::optionKey).collect(java.util.stream.Collectors.toSet());
                if (!optionKeys.containsAll(selected)) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "所选选项不属于该题");
                }
                Set<String> correctKeys = question.options().stream()
                        .filter(PaperQuestionOptionSnapshot::isCorrect)
                        .map(PaperQuestionOptionSnapshot::optionKey)
                        .collect(java.util.stream.Collectors.toSet());
                boolean correct = new HashSet<>(selected).equals(correctKeys);
                BigDecimal awarded = correct ? question.score() : BigDecimal.ZERO.setScale(2);
                objective = objective.add(awarded);
                jdbcTemplate.update("""
                        INSERT INTO attempt_answer (
                            attempt_id, paper_question_id, question_type, selected_option_keys,
                            answer_text, grading_status, awarded_score, graded_by, graded_at,
                            created_at, updated_at, created_by, updated_by
                        ) VALUES (?, ?, 'CHOICE', ?, NULL, 'AUTO_GRADED', ?, NULL, NULL, ?, ?, ?, ?)
                        """, attemptId, question.id(), json(selected), awarded, now, now,
                        principal.id(), principal.id());
            } else {
                hasShortAnswer = true;
                if (submission != null && submission.selectedOptionKeys() != null) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                            "简答题不得提交 selectedOptionKeys");
                }
                String answerText = submission == null ? null : submission.answerText();
                jdbcTemplate.update("""
                        INSERT INTO attempt_answer (
                            attempt_id, paper_question_id, question_type, selected_option_keys,
                            answer_text, grading_status, awarded_score, graded_by, graded_at,
                            created_at, updated_at, created_by, updated_by
                        ) VALUES (?, ?, 'SHORT_ANSWER', NULL, ?, 'PENDING_REVIEW', NULL, NULL, NULL, ?, ?, ?, ?)
                        """, attemptId, question.id(), answerText, now, now, principal.id(), principal.id());
            }
        }
        objective = objective.setScale(2, java.math.RoundingMode.UNNECESSARY);
        jdbcTemplate.update("""
                INSERT INTO grade (
                    attempt_id, objective_score, subjective_score, total_score, status,
                    published_by, published_at, created_at, updated_at, created_by, updated_by
                ) VALUES (?, ?, ?, ?, ?, NULL, NULL, ?, ?, ?, ?)
                """, attemptId, objective,
                hasShortAnswer ? null : BigDecimal.ZERO.setScale(2),
                hasShortAnswer ? null : objective,
                hasShortAnswer ? "PENDING_REVIEW" : "PENDING_PUBLISH",
                now, now, principal.id(), principal.id());
        jdbcTemplate.update("""
                UPDATE exam_attempt SET status = 'SUBMITTED', submitted_at = ?,
                    updated_at = ?, updated_by = ? WHERE id = ?
                """, now, now, principal.id(), attemptId);
        AttemptRow saved = requireAttempt(attemptId);
        return new AttemptSubmitResult(
                attemptId, "SUBMITTED", ExamJdbcSupport.toOffset(saved.submittedAt()));
    }

    AttemptRow requireAttempt(long attemptId) {
        List<AttemptRow> rows = jdbcTemplate.query("""
                SELECT * FROM exam_attempt WHERE id = ?
                """, (rs, rowNum) -> new AttemptRow(
                rs.getLong("id"), rs.getLong("exam_id"), rs.getLong("student_id"),
                rs.getString("status"), rs.getTimestamp("started_at"),
                rs.getTimestamp("submitted_at")), attemptId);
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "答卷不存在或不可见");
        }
        return rows.get(0);
    }

    List<PaperQuestionSnapshot> loadPaperQuestions(long examId) {
        Long paperId = jdbcTemplate.queryForObject(
                "SELECT paper_id FROM exam WHERE id = ?", Long.class, examId);
        if (paperId == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "测验不存在");
        }
        return jdbcTemplate.query("""
                SELECT * FROM paper_question WHERE paper_id = ? ORDER BY sort_order
                """, (rs, rowNum) -> {
            List<PaperQuestionOptionSnapshot> options = List.of();
            if ("CHOICE".equals(rs.getString("question_type"))) {
                try {
                    options = objectMapper.readValue(
                            rs.getString("options_snapshot"),
                            new TypeReference<List<PaperQuestionOptionSnapshot>>() { });
                } catch (JsonProcessingException exception) {
                    throw new IllegalStateException("无法解析选项快照", exception);
                }
            }
            return new PaperQuestionSnapshot(
                    rs.getLong("id"), rs.getString("question_type"), rs.getString("choice_mode"),
                    rs.getString("stem_snapshot"), rs.getString("reference_answer_snapshot"),
                    options, rs.getBigDecimal("score"), rs.getInt("sort_order"));
        }, paperId);
    }

    AttemptData toAttemptData(AttemptRow attempt, ExamContext exam) {
        List<StudentQuestionData> questions = loadPaperQuestions(exam.id()).stream()
                .map(question -> new StudentQuestionData(
                        question.id(), question.type(), question.choiceMode(), question.stem(),
                        question.score(), question.options().stream()
                        .map(option -> new StudentQuestionOption(option.optionKey(), option.optionText()))
                        .toList()))
                .toList();
        return new AttemptData(
                attempt.id(), exam.id(), exam.title(), attempt.status(),
                ExamJdbcSupport.toOffset(attempt.startedAt()),
                ExamJdbcSupport.toOffset(attempt.submittedAt()),
                exam.durationMinutes(), exam.endAt(), questions);
    }

    private List<AttemptRow> findAttempt(long examId, long studentId) {
        return jdbcTemplate.query("""
                SELECT * FROM exam_attempt WHERE exam_id = ? AND student_id = ?
                """, (rs, rowNum) -> new AttemptRow(
                rs.getLong("id"), rs.getLong("exam_id"), rs.getLong("student_id"),
                rs.getString("status"), rs.getTimestamp("started_at"),
                rs.getTimestamp("submitted_at")), examId, studentId);
    }

    private ExamData loadExamData(long examId) {
        return jdbcTemplate.queryForObject("""
                SELECT e.*, p.total_score AS full_score,
                       (SELECT COUNT(*) FROM paper_question pq WHERE pq.paper_id = e.paper_id) AS question_count
                FROM exam e JOIN paper p ON p.id = e.paper_id WHERE e.id = ?
                """, (rs, rowNum) -> toExamData(mapExamRow(rs)), examId);
    }

    private ExamRow mapExamRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ExamRow(
                rs.getLong("id"), rs.getLong("course_id"), rs.getLong("paper_id"),
                rs.getString("title"), rs.getString("description"),
                rs.getTimestamp("start_at"), rs.getTimestamp("end_at"),
                (Integer) rs.getObject("duration_minutes"), rs.getString("status"),
                rs.getBigDecimal("full_score"), rs.getInt("question_count"),
                rs.getTimestamp("created_at"), rs.getTimestamp("updated_at"));
    }

    private ExamData toExamData(ExamRow row) {
        return new ExamData(
                row.id(), row.courseId(), row.paperId(), row.title(), row.description(),
                ExamJdbcSupport.toOffset(row.startAt()), ExamJdbcSupport.toOffset(row.endAt()),
                row.durationMinutes(), row.status(), row.fullScore(), row.questionCount(),
                ExamJdbcSupport.toOffset(row.createdAt()), ExamJdbcSupport.toOffset(row.updatedAt()));
    }

    private String normalizeExamStatus(String raw, boolean requireNonBlank) {
        if (raw == null || raw.isBlank()) {
            if (requireNonBlank) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "status 不能为空");
            }
            return null;
        }
        String status = raw.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("DRAFT", "ACTIVE", "CLOSED").contains(status)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "status 不合法");
        }
        return status;
    }

    private static void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "分页参数不合法");
        }
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("无法序列化 JSON", exception);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    record AttemptRow(
            long id,
            long examId,
            long studentId,
            String status,
            Timestamp startedAt,
            Timestamp submittedAt) {
    }

    record PaperQuestionSnapshot(
            long id,
            String type,
            String choiceMode,
            String stem,
            String referenceAnswer,
            List<PaperQuestionOptionSnapshot> options,
            BigDecimal score,
            int sortOrder) {
    }

    private record ExamRow(
            long id,
            long courseId,
            long paperId,
            String title,
            String description,
            Timestamp startAt,
            Timestamp endAt,
            Integer durationMinutes,
            String status,
            BigDecimal fullScore,
            int questionCount,
            Timestamp createdAt,
            Timestamp updatedAt) {
    }
}
