package com.spm.exam.service;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.PageResponse;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.exam.dto.QuestionDtos.QuestionCreateRequest;
import com.spm.exam.dto.QuestionDtos.QuestionData;
import com.spm.exam.dto.QuestionDtos.QuestionImportError;
import com.spm.exam.dto.QuestionDtos.QuestionImportResult;
import com.spm.exam.dto.QuestionDtos.QuestionOptionData;
import com.spm.exam.dto.QuestionDtos.QuestionOptionInput;
import com.spm.exam.dto.QuestionDtos.QuestionUpdateRequest;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class QuestionService {

    private static final Pattern OPTION_KEY = Pattern.compile("^[A-Z][A-Z0-9]{0,7}$");
    private static final Pattern OPTION_LINE = Pattern.compile("^([^:：]+)[:：](.+)$");

    private final JdbcTemplate jdbcTemplate;
    private final ExamAccessService accessService;

    public QuestionService(JdbcTemplate jdbcTemplate, ExamAccessService accessService) {
        this.jdbcTemplate = jdbcTemplate;
        this.accessService = accessService;
    }

    public PageResponse<QuestionData> listQuestions(
            UserPrincipal principal,
            long courseId,
            String questionType,
            String keyword,
            int page,
            int size) {
        accessService.requireCourseManage(principal, courseId);
        String type = normalizeOptionalType(questionType);
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE course_id = ? AND status = 'ACTIVE'");
        args.add(courseId);
        if (type != null) {
            where.append(" AND question_type = ?");
            args.add(type);
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND LOWER(CAST(stem AS VARCHAR(100000))) LIKE ?");
            args.add("%" + keyword.trim().toLowerCase(Locale.ROOT) + "%");
        }
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((page - 1) * size);
        List<QuestionRow> rows = jdbcTemplate.query(
                "SELECT * FROM question" + where + " ORDER BY id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapQuestionRow(rs), pageArgs.toArray());
        Map<Long, List<QuestionOptionData>> options = loadOptions(rows.stream().map(QuestionRow::id).toList());
        List<QuestionData> records = rows.stream().map(row -> toData(row, options.getOrDefault(row.id(), List.of()))).toList();
        return new PageResponse<>(records, total == null ? 0 : total, page, size);
    }

    @Transactional
    public QuestionData createQuestion(UserPrincipal principal, QuestionCreateRequest request) {
        if (request == null || request.courseId() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "courseId 不能为空");
        }
        accessService.requireCourseManage(principal, request.courseId());
        ValidatedQuestion validated = validate(
                request.questionType(), request.choiceMode(), request.stem(), request.referenceAnswer(),
                request.defaultScore(), request.options());
        LocalDateTime now = ExamJdbcSupport.now();
        long id = ExamJdbcSupport.insert(jdbcTemplate, """
                INSERT INTO question (
                    course_id, question_type, choice_mode, stem, reference_answer, default_score,
                    analysis, status, created_at, updated_at, created_by, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?, ?, ?)
                """, request.courseId(), validated.type(), validated.choiceMode(), validated.stem(),
                validated.referenceAnswer(), validated.defaultScore(), blankToNull(request.analysis()),
                now, now, principal.id(), principal.id());
        insertOptions(id, validated.options(), principal.id(), now);
        return getQuestionData(id);
    }

    @Transactional
    public QuestionData updateQuestion(UserPrincipal principal, long questionId, QuestionUpdateRequest request) {
        QuestionRow existing = requireQuestion(questionId);
        accessService.requireCourseManage(principal, existing.courseId());
        if (request == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "请求体不能为空");
        }
        ValidatedQuestion validated = validate(
                request.questionType(), request.choiceMode(), request.stem(), request.referenceAnswer(),
                request.defaultScore(), request.options());
        List<QuestionOptionData> existingOptions = loadOptions(List.of(questionId))
                .getOrDefault(questionId, List.of());
        boolean structuralChange = !existing.questionType().equals(validated.type())
                || !java.util.Objects.equals(existing.choiceMode(), validated.choiceMode())
                || !optionFingerprint(existingOptions).equals(inputOptionFingerprint(validated.options()));
        if (structuralChange) {
            Integer inProgress = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM attempt_answer aa
                    JOIN exam_attempt ea ON ea.id = aa.attempt_id
                    JOIN paper_question pq ON pq.id = aa.paper_question_id
                    WHERE pq.question_id = ? AND ea.status = 'IN_PROGRESS'
                    """, Integer.class, questionId);
            if (inProgress != null && inProgress > 0) {
                throw new BusinessException(ErrorCode.CONFLICT, "题目正被进行中的答卷引用，不能修改题型或选项");
            }
        }
        LocalDateTime now = ExamJdbcSupport.now();
        jdbcTemplate.update("""
                UPDATE question SET question_type = ?, choice_mode = ?, stem = ?, reference_answer = ?,
                    default_score = ?, analysis = ?, updated_at = ?, updated_by = ?
                WHERE id = ?
                """, validated.type(), validated.choiceMode(), validated.stem(), validated.referenceAnswer(),
                validated.defaultScore(), blankToNull(request.analysis()), now, principal.id(), questionId);
        jdbcTemplate.update("DELETE FROM question_option WHERE question_id = ?", questionId);
        insertOptions(questionId, validated.options(), principal.id(), now);
        return getQuestionData(questionId);
    }

    @Transactional
    public QuestionData archiveQuestion(UserPrincipal principal, long questionId) {
        QuestionRow existing = requireQuestion(questionId);
        accessService.requireCourseManage(principal, existing.courseId());
        if (!"ARCHIVED".equals(existing.status())) {
            jdbcTemplate.update("""
                    UPDATE question SET status = 'ARCHIVED', updated_at = ?, updated_by = ? WHERE id = ?
                    """, ExamJdbcSupport.now(), principal.id(), questionId);
        }
        return getQuestionData(questionId);
    }

    @Transactional
    public QuestionImportResult importQuestions(
            UserPrincipal principal,
            long courseId,
            MultipartFile file) {
        accessService.requireCourseManage(principal, courseId);
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "导入文件不能为空");
        }
        if (file.getSize() > 5L * 1024 * 1024) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "导入文件不能超过 5 MB");
        }
        String fileName = safeFileName(file.getOriginalFilename());
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw new BusinessException(ErrorCode.UNSUPPORTED_MEDIA_TYPE, "仅支持 .xlsx 文件");
        }
        LocalDateTime submittedAt = ExamJdbcSupport.now();
        long batchId = ExamJdbcSupport.insert(jdbcTemplate, """
                INSERT INTO question_import_batch (
                    course_id, file_name, status, total_rows, success_rows, failed_rows,
                    submitted_at, created_at, updated_at, created_by, updated_by
                ) VALUES (?, ?, 'PROCESSING', 0, 0, 0, ?, ?, ?, ?, ?)
                """, courseId, fileName, submittedAt, submittedAt, submittedAt, principal.id(), principal.id());

        List<QuestionImportError> errors = new ArrayList<>();
        int totalRows = 0;
        int successRows = 0;
        try (InputStream input = file.getInputStream(); Workbook workbook = WorkbookFactory.create(input)) {
            if (workbook.getNumberOfSheets() == 0) {
                errors.add(new QuestionImportError(1, null, "工作簿中没有工作表", fileName));
            } else {
                Sheet sheet = workbook.getSheetAt(0);
                HeaderMap headers = readHeaders(sheet.getRow(0), errors);
                if (headers.valid()) {
                    DataFormatter formatter = new DataFormatter(Locale.ROOT);
                    for (int rowIndex = 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
                        Row row = sheet.getRow(rowIndex);
                        if (row == null || isBlankRow(row, formatter)) {
                            continue;
                        }
                        totalRows++;
                        int excelRowNumber = rowIndex + 1;
                        Map<String, String> values = new HashMap<>();
                        for (Map.Entry<String, Integer> entry : headers.columns().entrySet()) {
                            values.put(entry.getKey(), cellText(row.getCell(entry.getValue()), formatter));
                        }
                        ParsedImportRow parsed = null;
                        try {
                            parsed = parseImportRow(values);
                            ValidatedQuestion validated = validate(
                                    parsed.questionType(), parsed.choiceMode(), parsed.stem(),
                                    parsed.referenceAnswer(), parsed.defaultScore(), parsed.options());
                            LocalDateTime now = ExamJdbcSupport.now();
                            long questionId = ExamJdbcSupport.insert(jdbcTemplate, """
                                    INSERT INTO question (
                                        course_id, import_batch_id, source_row_number, question_type,
                                        choice_mode, stem, reference_answer, default_score, analysis,
                                        status, created_at, updated_at, created_by, updated_by
                                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?, ?, ?)
                                    """, courseId, batchId, excelRowNumber, validated.type(),
                                    validated.choiceMode(), validated.stem(), validated.referenceAnswer(),
                                    validated.defaultScore(), blankToNull(values.get("analysis")),
                                    now, now, principal.id(), principal.id());
                            insertOptions(questionId, validated.options(), principal.id(), now);
                            successRows++;
                        } catch (BusinessException ex) {
                            errors.add(new QuestionImportError(
                                    excelRowNumber,
                                    parsed == null ? "row" : parsed.errorColumn(),
                                    truncate(ex.getMessage(), 500),
                                    truncate(parsed == null ? values.toString() : parsed.rawSummary(), 1000)));
                        }
                    }
                }
            }
        } catch (Exception exception) {
            errors.add(new QuestionImportError(1, null, "无法解析 .xlsx 文件，请检查模板格式", fileName));
        }

        int failedRows = Math.max(totalRows - successRows, 0);
        String status;
        if (totalRows > 0 && failedRows == 0) {
            status = "COMPLETED";
        } else if (successRows > 0) {
            status = "PARTIAL";
        } else {
            status = "FAILED";
        }
        LocalDateTime completedAt = ExamJdbcSupport.now();
        jdbcTemplate.update("""
                UPDATE question_import_batch SET status = ?, total_rows = ?, success_rows = ?,
                    failed_rows = ?, completed_at = ?, updated_at = ?, updated_by = ?
                WHERE id = ?
                """, status, totalRows, successRows, failedRows, completedAt, completedAt,
                principal.id(), batchId);
        for (QuestionImportError error : errors) {
            jdbcTemplate.update("""
                    INSERT INTO question_import_error (
                        batch_id, row_number, column_name, error_message, raw_value,
                        created_at, updated_at, created_by, updated_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, batchId, error.rowNumber(), blankToNull(error.columnName()),
                    error.errorMessage(), blankToNull(error.rawValue()), completedAt, completedAt,
                    principal.id(), principal.id());
        }
        return new QuestionImportResult(
                batchId, courseId, fileName, status, totalRows, successRows, failedRows,
                List.copyOf(errors), ExamJdbcSupport.toOffset(submittedAt),
                ExamJdbcSupport.toOffset(completedAt));
    }

    private QuestionData getQuestionData(long questionId) {
        QuestionRow row = requireQuestion(questionId);
        return toData(row, loadOptions(List.of(questionId)).getOrDefault(questionId, List.of()));
    }

    private QuestionRow requireQuestion(long questionId) {
        List<QuestionRow> rows = jdbcTemplate.query(
                "SELECT * FROM question WHERE id = ?", (rs, rowNum) -> mapQuestionRow(rs), questionId);
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "题目不存在");
        }
        return rows.get(0);
    }

    private void insertOptions(long questionId, List<QuestionOptionInput> options,
                               long userId, LocalDateTime now) {
        if (options == null) {
            return;
        }
        for (QuestionOptionInput option : options) {
            jdbcTemplate.update("""
                    INSERT INTO question_option (
                        question_id, option_key, option_text, is_correct, sort_order,
                        created_at, updated_at, created_by, updated_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, questionId, option.optionKey(), option.optionText(), option.isCorrect(),
                    option.sortOrder(), now, now, userId, userId);
        }
    }

    private ValidatedQuestion validate(
            String rawType,
            String rawChoiceMode,
            String rawStem,
            String rawReferenceAnswer,
            BigDecimal defaultScore,
            List<QuestionOptionInput> rawOptions) {
        String type = rawType == null ? "" : rawType.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("CHOICE", "SHORT_ANSWER").contains(type)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "questionType 只能是 CHOICE 或 SHORT_ANSWER");
        }
        String stem = requireText(rawStem, "题干不能为空", 100000);
        BigDecimal score = requireScore(defaultScore, "defaultScore 必须大于 0 且最多两位小数");
        String choiceMode = blankToNull(rawChoiceMode);
        if ("CHOICE".equals(type)) {
            choiceMode = choiceMode == null ? null : choiceMode.toUpperCase(Locale.ROOT);
            if (!Set.of("SINGLE", "MULTIPLE").contains(choiceMode)) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "选择题 choiceMode 必须是 SINGLE 或 MULTIPLE");
            }
            if (rawReferenceAnswer != null && !rawReferenceAnswer.isBlank()) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "选择题 referenceAnswer 必须为空");
            }
            if (rawOptions == null || rawOptions.size() < 2 || rawOptions.size() > 8) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "选择题必须提供 2–8 个选项");
            }
            List<QuestionOptionInput> normalized = new ArrayList<>();
            Set<String> keys = new HashSet<>();
            int correct = 0;
            for (int index = 0; index < rawOptions.size(); index++) {
                QuestionOptionInput option = rawOptions.get(index);
                if (option == null) {
                    throw new BusinessException(ErrorCode.VALIDATION_ERROR, "选项不能为空");
                }
                String key = option.optionKey() == null ? "" : option.optionKey().trim().toUpperCase(Locale.ROOT);
                if (!OPTION_KEY.matcher(key).matches() || !keys.add(key)) {
                    throw new BusinessException(ErrorCode.VALIDATION_ERROR, "optionKey 格式错误或在题内重复");
                }
                String text = requireText(option.optionText(), "optionText 不能为空", 2000);
                if (option.isCorrect() == null) {
                    throw new BusinessException(ErrorCode.VALIDATION_ERROR, "isCorrect 不能为空");
                }
                int sortOrder = option.sortOrder() == null ? index : option.sortOrder();
                if (sortOrder < 0) {
                    throw new BusinessException(ErrorCode.VALIDATION_ERROR, "sortOrder 不能小于 0");
                }
                if (option.isCorrect()) {
                    correct++;
                }
                normalized.add(new QuestionOptionInput(key, text, option.isCorrect(), sortOrder));
            }
            if ("SINGLE".equals(choiceMode) && correct != 1) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "单选题必须且只能有一个正确选项");
            }
            if ("MULTIPLE".equals(choiceMode) && (correct < 1 || correct == normalized.size())) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "多选题至少一个且不能全部选项都正确");
            }
            return new ValidatedQuestion(type, choiceMode, stem, null, score, normalized);
        }
        if (choiceMode != null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "简答题 choiceMode 必须为空");
        }
        if (rawOptions != null && !rawOptions.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "简答题 options 必须为空");
        }
        String reference = rawReferenceAnswer == null || rawReferenceAnswer.isBlank()
                ? null : rawReferenceAnswer.trim();
        return new ValidatedQuestion(type, null, stem, reference, score, List.of());
    }

    private ParsedImportRow parseImportRow(Map<String, String> values) {
        String rawType = values.getOrDefault("questionType", "").trim().toUpperCase(Locale.ROOT);
        String rawMode = blankToNull(values.get("choiceMode"));
        String stem = values.get("stem");
        String referenceAnswer = blankToNull(values.get("referenceAnswer"));
        String scoreText = blankToNull(values.get("defaultScore"));
        String optionsText = blankToNull(values.get("options"));
        String correctText = blankToNull(values.get("correctOptions"));
        List<String> correctKeys = new ArrayList<>();
        if (correctText != null) {
            for (String part : correctText.split("[,，;；\\s]+")) {
                if (!part.isBlank()) {
                    correctKeys.add(part.trim().toUpperCase(Locale.ROOT));
                }
            }
        }
        if ("CHOICE".equals(rawType) && rawMode == null) {
            rawMode = correctKeys.size() <= 1 ? "SINGLE" : "MULTIPLE";
        }
        List<QuestionOptionInput> options = null;
        if ("CHOICE".equals(rawType)) {
            options = new ArrayList<>();
            if (optionsText != null) {
                String[] lines = optionsText.split("[|\\n\\r]+");
                for (int index = 0; index < lines.length; index++) {
                    String line = lines[index].trim();
                    if (line.isEmpty()) {
                        continue;
                    }
                    Matcher matcher = OPTION_LINE.matcher(line);
                    if (!matcher.matches()) {
                        throw new BusinessException(ErrorCode.VALIDATION_ERROR, "options 格式应为 A:选项文本|B:选项文本");
                    }
                    String key = matcher.group(1).trim().toUpperCase(Locale.ROOT);
                    options.add(new QuestionOptionInput(
                            key, matcher.group(2).trim(), correctKeys.contains(key), index));
                }
            }
            if (correctText != null) {
                for (QuestionOptionInput option : options) {
                    if (option.isCorrect() == null || !option.isCorrect()) {
                        boolean isCorrect = correctKeys.contains(option.optionKey());
                        options.set(options.indexOf(option), new QuestionOptionInput(
                                option.optionKey(), option.optionText(), isCorrect, option.sortOrder()));
                    }
                }
            }
        }
        BigDecimal score = null;
        if (scoreText != null) {
            try {
                score = new BigDecimal(scoreText);
            } catch (NumberFormatException exception) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "defaultScore 不是有效数字");
            }
        }
        return new ParsedImportRow(rawType, rawMode, stem, referenceAnswer, score, options,
                optionsText + " / " + correctText);
    }

    private static String requireText(String value, String message, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, message);
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, message + "（长度过长）");
        }
        return trimmed;
    }

    private static BigDecimal requireScore(BigDecimal score, String message) {
        if (score == null || score.compareTo(BigDecimal.ZERO) <= 0
                || score.stripTrailingZeros().scale() > 2
                || score.compareTo(new BigDecimal("999999.99")) > 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, message);
        }
        return score.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String normalizeOptionalType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("CHOICE", "SHORT_ANSWER").contains(normalized)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "questionType 不合法");
        }
        return normalized;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String safeFileName(String original) {
        String name = original == null ? "questions.xlsx" : original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        return name.isEmpty() ? "questions.xlsx" : truncate(name, 255);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String optionFingerprint(List<QuestionOptionData> options) {
        return options.stream()
                .map(o -> o.optionKey() + "|" + o.optionText() + "|" + o.isCorrect() + "|" + o.sortOrder())
                .sorted()
                .reduce("", (left, right) -> left + ";" + right);
    }

    private static String inputOptionFingerprint(List<QuestionOptionInput> options) {
        if (options == null) {
            return "";
        }
        return options.stream()
                .map(o -> o.optionKey() + "|" + o.optionText() + "|" + o.isCorrect() + "|" + o.sortOrder())
                .sorted()
                .reduce("", (left, right) -> left + ";" + right);
    }

    private HeaderMap readHeaders(Row headerRow, List<QuestionImportError> errors) {
        if (headerRow == null) {
            errors.add(new QuestionImportError(1, null, "缺少表头行", ""));
            return new HeaderMap(Map.of(), false);
        }
        Map<String, String> aliases = new LinkedHashMap<>();
        aliases.put("questionType", "questionType");
        aliases.put("题型", "questionType");
        aliases.put("choiceMode", "choiceMode");
        aliases.put("选项模式", "choiceMode");
        aliases.put("stem", "stem");
        aliases.put("题干", "stem");
        aliases.put("referenceAnswer", "referenceAnswer");
        aliases.put("参考答案", "referenceAnswer");
        aliases.put("defaultScore", "defaultScore");
        aliases.put("默认分值", "defaultScore");
        aliases.put("analysis", "analysis");
        aliases.put("解析", "analysis");
        aliases.put("options", "options");
        aliases.put("选项", "options");
        aliases.put("correctOptions", "correctOptions");
        aliases.put("正确选项", "correctOptions");
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        Map<String, Integer> columns = new HashMap<>();
        for (Cell cell : headerRow) {
            String raw = cellText(cell, formatter);
            String key = aliases.get(raw);
            if (key != null) {
                columns.put(key, cell.getColumnIndex());
            }
        }
        for (String required : List.of("questionType", "stem", "defaultScore")) {
            if (!columns.containsKey(required)) {
                errors.add(new QuestionImportError(1, required, "缺少必需列：" + required, rawHeaderSummary(headerRow, formatter)));
            }
        }
        return new HeaderMap(columns, errors.isEmpty());
    }

    private static String rawHeaderSummary(Row row, DataFormatter formatter) {
        List<String> values = new ArrayList<>();
        for (Cell cell : row) {
            values.add(cellText(cell, formatter));
        }
        return String.join(",", values);
    }

    private static String cellText(Cell cell, DataFormatter formatter) {
        return cell == null ? "" : formatter.formatCellValue(cell).trim();
    }

    private static boolean isBlankRow(Row row, DataFormatter formatter) {
        for (Cell cell : row) {
            if (!cellText(cell, formatter).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private List<QuestionRow> mapQuestionRows(List<QuestionRow> rows) {
        return rows;
    }

    private QuestionRow mapQuestionRow(ResultSet rs) throws SQLException {
        return new QuestionRow(
                rs.getLong("id"), rs.getLong("course_id"),
                (Long) rs.getObject("import_batch_id"),
                (Integer) rs.getObject("source_row_number"),
                rs.getString("question_type"), rs.getString("choice_mode"),
                rs.getString("stem"), rs.getString("reference_answer"),
                rs.getBigDecimal("default_score"), rs.getString("analysis"),
                rs.getString("status"), rs.getTimestamp("created_at"),
                rs.getTimestamp("updated_at"));
    }

    private QuestionData toData(QuestionRow row, List<QuestionOptionData> options) {
        return new QuestionData(
                row.id(), row.courseId(), row.importBatchId(), row.sourceRowNumber(),
                row.questionType(), row.choiceMode(), row.stem(), row.referenceAnswer(),
                row.defaultScore(), row.analysis(), row.status(), options,
                ExamJdbcSupport.toOffset(row.createdAt()), ExamJdbcSupport.toOffset(row.updatedAt()));
    }

    private Map<Long, List<QuestionOptionData>> loadOptions(List<Long> questionIds) {
        if (questionIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(questionIds.size(), "?"));
        List<OptionRow> rows = jdbcTemplate.query(
                "SELECT * FROM question_option WHERE question_id IN (" + placeholders + ") ORDER BY question_id, sort_order, id",
                (rs, rowNum) -> new OptionRow(
                        rs.getLong("question_id"), rs.getLong("id"), rs.getString("option_key"),
                        rs.getString("option_text"), rs.getBoolean("is_correct"),
                        rs.getInt("sort_order")),
                questionIds.toArray());
        Map<Long, List<QuestionOptionData>> result = new HashMap<>();
        for (OptionRow row : rows) {
            result.computeIfAbsent(row.questionId(), ignored -> new ArrayList<>())
                    .add(new QuestionOptionData(row.id(), row.optionKey(), row.optionText(),
                            row.isCorrect(), row.sortOrder()));
        }
        return result;
    }

    private record ValidatedQuestion(
            String type,
            String choiceMode,
            String stem,
            String referenceAnswer,
            BigDecimal defaultScore,
            List<QuestionOptionInput> options) {
    }

    private record ParsedImportRow(
            String questionType,
            String choiceMode,
            String stem,
            String referenceAnswer,
            BigDecimal defaultScore,
            List<QuestionOptionInput> options,
            String rawSummary) {

        String errorColumn() {
            return null;
        }
    }

    private record HeaderMap(Map<String, Integer> columns, boolean valid) {
    }

    private record QuestionRow(
            long id,
            long courseId,
            Long importBatchId,
            Integer sourceRowNumber,
            String questionType,
            String choiceMode,
            String stem,
            String referenceAnswer,
            BigDecimal defaultScore,
            String analysis,
            String status,
            Timestamp createdAt,
            Timestamp updatedAt) {
    }

    private record OptionRow(
            long questionId,
            long id,
            String optionKey,
            String optionText,
            boolean isCorrect,
            int sortOrder) {
    }
}
