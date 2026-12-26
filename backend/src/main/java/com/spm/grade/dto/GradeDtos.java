package com.spm.grade.dto;

import com.spm.exam.dto.PaperDtos.PaperQuestionOptionSnapshot;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public final class GradeDtos {

    private GradeDtos() {
    }

    public record AttemptSummary(
            Long attemptId,
            Long examId,
            Long studentId,
            String studentUsername,
            String studentDisplayName,
            OffsetDateTime submittedAt,
            String gradeStatus,
            BigDecimal objectiveScore,
            BigDecimal subjectiveScore,
            BigDecimal totalScore,
            OffsetDateTime publishedAt) {
    }

    public record ReviewAnswerData(
            Long answerId,
            Long paperQuestionId,
            String questionType,
            String choiceMode,
            String stem,
            BigDecimal fullScore,
            List<PaperQuestionOptionSnapshot> options,
            List<String> selectedOptionKeys,
            String answerText,
            Boolean isCorrect,
            String referenceAnswer,
            String gradingStatus,
            BigDecimal awardedScore,
            String teacherComment,
            Long gradedBy,
            OffsetDateTime gradedAt) {
    }

    public record AttemptReviewData(
            Long attemptId,
            Long examId,
            String examTitle,
            Long studentId,
            String studentUsername,
            String studentDisplayName,
            OffsetDateTime startedAt,
            OffsetDateTime submittedAt,
            String gradeStatus,
            BigDecimal objectiveScore,
            BigDecimal subjectiveScore,
            BigDecimal totalScore,
            BigDecimal fullScore,
            OffsetDateTime publishedAt,
            Long publishedBy,
            List<ReviewAnswerData> answers) {
    }

    public record GradeShortAnswerRequest(
            BigDecimal score,
            String comment,
            String reason) {
    }

    public record ShortAnswerGradeResult(
            Long attemptId,
            Long answerId,
            BigDecimal awardedScore,
            String gradingStatus,
            String gradeStatus,
            BigDecimal objectiveScore,
            BigDecimal subjectiveScore,
            BigDecimal totalScore) {
    }

    public record PublishGradesRequest(
            List<Long> attemptIds,
            String reason) {
    }

    public record PublishGradesResult(
            Long examId,
            int publishedCount,
            List<Long> publishedAttemptIds,
            OffsetDateTime publishedAt) {
    }

    public record StudentGradeData(
            Long gradeId,
            Long attemptId,
            Long examId,
            String examTitle,
            Long courseId,
            String courseTitle,
            BigDecimal objectiveScore,
            BigDecimal subjectiveScore,
            BigDecimal totalScore,
            BigDecimal fullScore,
            String status,
            OffsetDateTime publishedAt) {
    }
}
