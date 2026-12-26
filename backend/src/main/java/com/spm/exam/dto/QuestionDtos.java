package com.spm.exam.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public final class QuestionDtos {

    private QuestionDtos() {
    }

    public record QuestionOptionInput(
            String optionKey,
            String optionText,
            Boolean isCorrect,
            Integer sortOrder) {
    }

    public record QuestionCreateRequest(
            Long courseId,
            String questionType,
            String choiceMode,
            String stem,
            String referenceAnswer,
            BigDecimal defaultScore,
            String analysis,
            List<QuestionOptionInput> options) {
    }

    public record QuestionUpdateRequest(
            String questionType,
            String choiceMode,
            String stem,
            String referenceAnswer,
            BigDecimal defaultScore,
            String analysis,
            List<QuestionOptionInput> options) {
    }

    public record QuestionOptionData(
            Long id,
            String optionKey,
            String optionText,
            boolean isCorrect,
            int sortOrder) {
    }

    public record QuestionData(
            Long id,
            Long courseId,
            Long importBatchId,
            Integer sourceRowNumber,
            String questionType,
            String choiceMode,
            String stem,
            String referenceAnswer,
            BigDecimal defaultScore,
            String analysis,
            String status,
            List<QuestionOptionData> options,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }

    public record QuestionImportError(
            int rowNumber,
            String columnName,
            String errorMessage,
            String rawValue) {
    }

    public record QuestionImportResult(
            Long batchId,
            Long courseId,
            String fileName,
            String status,
            int totalRows,
            int successRows,
            int failedRows,
            List<QuestionImportError> errors,
            OffsetDateTime submittedAt,
            OffsetDateTime completedAt) {
    }
}
