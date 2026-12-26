package com.spm.exam.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public final class ExamDtos {

    private ExamDtos() {
    }

    public record ExamCreateRequest(
            Long courseId,
            Long paperId,
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Integer durationMinutes) {
    }

    public record ExamData(
            Long id,
            Long courseId,
            Long paperId,
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Integer durationMinutes,
            String status,
            BigDecimal fullScore,
            int questionCount,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }

    public record ExamStatusUpdateRequest(String status) {
    }

    public record StudentQuestionOption(
            String optionKey,
            String optionText) {
    }

    public record StudentQuestionData(
            Long paperQuestionId,
            String questionType,
            String choiceMode,
            String stem,
            BigDecimal score,
            List<StudentQuestionOption> options) {
    }

    public record AttemptData(
            Long id,
            Long examId,
            String examTitle,
            String status,
            OffsetDateTime startedAt,
            OffsetDateTime submittedAt,
            Integer durationMinutes,
            OffsetDateTime endAt,
            List<StudentQuestionData> questions) {
    }

    public record AnswerSubmission(
            Long paperQuestionId,
            List<String> selectedOptionKeys,
            String answerText) {
    }

    public record SubmitAttemptRequest(List<AnswerSubmission> answers) {
    }

    public record AttemptSubmitResult(
            Long attemptId,
            String status,
            OffsetDateTime submittedAt) {
    }
}
