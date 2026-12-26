package com.spm.exam.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public final class PaperDtos {

    private PaperDtos() {
    }

    public record PaperRatioRuleInput(
            String metric,
            String questionType,
            BigDecimal targetRatio) {
    }

    public record PaperAssembleRequest(
            Long courseId,
            String title,
            String description,
            Integer totalQuestionCount,
            BigDecimal totalScore,
            List<PaperRatioRuleInput> ratioRules) {
    }

    public record PaperRatioRuleData(
            String metric,
            String questionType,
            BigDecimal targetRatio,
            BigDecimal actualRatio,
            boolean satisfied) {
    }

    public record PaperQuestionOptionSnapshot(
            String optionKey,
            String optionText,
            boolean isCorrect,
            int sortOrder) {
    }

    public record PaperQuestionData(
            Long id,
            Long questionId,
            String questionType,
            String choiceMode,
            String stem,
            String referenceAnswer,
            List<PaperQuestionOptionSnapshot> options,
            BigDecimal score,
            int sortOrder) {
    }

    public record PaperData(
            Long id,
            Long courseId,
            String title,
            String description,
            BigDecimal totalScore,
            String status,
            int questionCount,
            List<PaperRatioRuleData> ratioRules,
            List<PaperQuestionData> questions,
            Long createdBy,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }
}
