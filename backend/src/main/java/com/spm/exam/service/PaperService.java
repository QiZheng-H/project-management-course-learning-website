package com.spm.exam.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.spm.auth.security.UserPrincipal;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.exam.dto.PaperDtos.PaperAssembleRequest;
import com.spm.exam.dto.PaperDtos.PaperData;
import com.spm.exam.dto.PaperDtos.PaperQuestionData;
import com.spm.exam.dto.PaperDtos.PaperQuestionOptionSnapshot;
import com.spm.exam.dto.PaperDtos.PaperRatioRuleData;
import com.spm.exam.dto.PaperDtos.PaperRatioRuleInput;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class PaperService {

    private static final int MAX_SEARCH_NODES = 350_000;
    private static final int MAX_SOLUTIONS = 5_000;

    private final JdbcTemplate jdbcTemplate;
    private final ExamAccessService accessService;
    private final ObjectMapper objectMapper;

    public PaperService(JdbcTemplate jdbcTemplate, ExamAccessService accessService, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.accessService = accessService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public PaperData assemblePaper(UserPrincipal principal, PaperAssembleRequest request) {
        validateRequest(request);
        accessService.requireCourseManage(principal, request.courseId());
        int totalCount = request.totalQuestionCount();
        BigDecimal totalScore = normalizeScore(request.totalScore());
        int totalCents = totalScore.movePointRight(2).intValueExact();
        Map<String, Map<String, BigDecimal>> rules = validateRules(request.ratioRules());
        Map<String, BigDecimal> countRatios = rules.getOrDefault("QUESTION_COUNT", Map.of());
        Map<String, BigDecimal> scoreRatios = rules.getOrDefault("SCORE", Map.of());
        List<BankQuestion> bank = loadBank(request.courseId());
        Map<String, Integer> fixedCounts = countRatios.isEmpty()
                ? Map.of() : splitIntegers(totalCount, countRatios);
        Map<String, Integer> fixedScores = scoreRatios.isEmpty()
                ? Map.of() : splitIntegers(totalCents, scoreRatios);
        List<BankQuestion> selected = findSelection(
                bank, totalCount, totalCents, fixedCounts, scoreRatios, fixedScores);
        if (selected.isEmpty()) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "题库中不存在满足题量、总分及比例约束的可用题目组合");
        }

        LocalDateTime now = ExamJdbcSupport.now();
        long paperId = ExamJdbcSupport.insert(jdbcTemplate, """
                INSERT INTO paper (
                    course_id, title, description, total_score, status,
                    created_at, updated_at, created_by, updated_by
                ) VALUES (?, ?, ?, ?, 'DRAFT', ?, ?, ?, ?)
                """, request.courseId(), request.title().trim(), blankToNull(request.description()),
                totalScore, now, now, principal.id(), principal.id());
        for (PaperRatioRuleInput rule : request.ratioRules()) {
            jdbcTemplate.update("""
                    INSERT INTO paper_ratio_rule (
                        paper_id, metric, question_type, target_ratio,
                        created_at, updated_at, created_by, updated_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, paperId, rule.metric(), rule.questionType(), rule.targetRatio(), now, now,
                    principal.id(), principal.id());
        }
        selected.sort(Comparator.comparingLong(BankQuestion::id));
        int sortOrder = 0;
        for (BankQuestion question : selected) {
            String optionsJson = null;
            if ("CHOICE".equals(question.type())) {
                List<PaperQuestionOptionSnapshot> options = question.options().stream()
                        .map(option -> new PaperQuestionOptionSnapshot(
                                option.optionKey(), option.optionText(), option.isCorrect(), option.sortOrder()))
                        .toList();
                try {
                    optionsJson = objectMapper.writeValueAsString(options);
                } catch (JsonProcessingException exception) {
                    throw new IllegalStateException("无法序列化选项快照", exception);
                }
            }
            jdbcTemplate.update("""
                    INSERT INTO paper_question (
                        paper_id, question_id, question_type, choice_mode, stem_snapshot,
                        reference_answer_snapshot, options_snapshot, score, sort_order,
                        created_at, updated_at, created_by, updated_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, paperId, question.id(), question.type(), question.choiceMode(),
                    question.stem(), question.referenceAnswer(), optionsJson,
                    cents(question.scoreCents()), sortOrder++, now, now, principal.id(), principal.id());
        }
        return getPaperInternal(paperId);
    }

    public PaperData getPaper(UserPrincipal principal, long paperId) {
        PaperHeader header = requirePaper(paperId);
        accessService.requireCourseManage(principal, header.courseId());
        return getPaperInternal(paperId);
    }

    private PaperData getPaperInternal(long paperId) {
        PaperHeader header = requirePaper(paperId);
        List<PaperRatioRuleData> ratioRules = jdbcTemplate.query("""
                SELECT metric, question_type, target_ratio
                FROM paper_ratio_rule WHERE paper_id = ? ORDER BY metric, question_type
                """, (rs, rowNum) -> new RuleRow(
                rs.getString("metric"), rs.getString("question_type"),
                rs.getBigDecimal("target_ratio")), paperId).stream().map(row -> {
            BigDecimal actual = actualRatio(paperId, row.metric(), row.questionType());
            boolean satisfied = actual.subtract(row.targetRatio()).abs()
                    .compareTo(new BigDecimal("0.0001")) <= 0;
            return new PaperRatioRuleData(
                    row.metric(), row.questionType(), row.targetRatio(), actual, satisfied);
        }).toList();
        List<PaperQuestionData> questions = jdbcTemplate.query("""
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
            return new PaperQuestionData(
                    rs.getLong("id"), rs.getLong("question_id"), rs.getString("question_type"),
                    rs.getString("choice_mode"), rs.getString("stem_snapshot"),
                    rs.getString("reference_answer_snapshot"), options,
                    rs.getBigDecimal("score"), rs.getInt("sort_order"));
        }, paperId);
        return new PaperData(
                header.id(), header.courseId(), header.title(), header.description(),
                header.totalScore(), header.status(), questions.size(), ratioRules, questions,
                header.createdBy(), ExamJdbcSupport.toOffset(header.createdAt()),
                ExamJdbcSupport.toOffset(header.updatedAt()));
    }

    private List<BankQuestion> findSelection(
            List<BankQuestion> bank,
            int totalCount,
            int totalCents,
            Map<String, Integer> fixedCounts,
            Map<String, BigDecimal> scoreRatios,
            Map<String, Integer> fixedScores) {
        List<String> types = List.of("CHOICE", "SHORT_ANSWER");
        Map<String, List<BankQuestion>> byType = new LinkedHashMap<>();
        for (String type : types) {
            List<BankQuestion> candidates = bank.stream().filter(q -> q.type().equals(type))
                    .sorted(Comparator.comparingInt(BankQuestion::scoreCents)
                            .thenComparingLong(BankQuestion::id)).toList();
            byType.put(type, candidates);
            if (fixedCounts.getOrDefault(type, 0) > candidates.size()) {
                return List.of();
            }
        }
        String firstType = types.get(0);
        String secondType = types.get(1);
        List<Integer> firstCounts = possibleCounts(
                firstType, byType.get(firstType).size(), totalCount, fixedCounts, scoreRatios);
        List<Integer> secondCounts = possibleCounts(
                secondType, byType.get(secondType).size(), totalCount, fixedCounts, scoreRatios);
        Map<String, List<Integer>> firstSolutions = findTypeSolutions(
                byType.get(firstType), firstCounts,
                scoreRatios.containsKey(firstType) ? fixedScores.get(firstType) : null);
        Map<String, List<Integer>> secondSolutions = findTypeSolutions(
                byType.get(secondType), secondCounts,
                scoreRatios.containsKey(secondType) ? fixedScores.get(secondType) : null);
        Map<Integer, Map<Integer, List<Integer>>> firstGrouped = groupSolutions(firstSolutions);
        Map<Integer, Map<Integer, List<Integer>>> secondGrouped = groupSolutions(secondSolutions);
        for (int firstCount : firstCounts) {
            int secondCount = totalCount - firstCount;
            if (!secondCounts.contains(secondCount)) {
                continue;
            }
            Map<Integer, List<Integer>> firstSums = firstGrouped.getOrDefault(firstCount, Map.of());
            Map<Integer, List<Integer>> secondSums = secondGrouped.getOrDefault(secondCount, Map.of());
            for (Map.Entry<Integer, List<Integer>> entry : firstSums.entrySet()) {
                int remaining = totalCents - entry.getKey();
                if (secondSums.containsKey(remaining)) {
                    List<BankQuestion> selected = new ArrayList<>();
                    entry.getValue().forEach(index -> selected.add(byType.get(firstType).get(index)));
                    secondSums.get(remaining).forEach(index -> selected.add(byType.get(secondType).get(index)));
                    return selected;
                }
            }
        }
        return List.of();
    }

    private List<Integer> possibleCounts(
            String type,
            int bankSize,
            int totalCount,
            Map<String, Integer> fixedCounts,
            Map<String, BigDecimal> scoreRatios) {
        if (fixedCounts.containsKey(type)) {
            return List.of(fixedCounts.get(type));
        }
        int start = scoreRatios.containsKey(type) ? 1 : 0;
        List<Integer> counts = new ArrayList<>();
        for (int count = start; count <= Math.min(totalCount, bankSize); count++) {
            counts.add(count);
        }
        return counts;
    }

    private Map<String, List<Integer>> findTypeSolutions(
            List<BankQuestion> questions,
            List<Integer> allowedCounts,
            Integer targetScoreCents) {
        Map<String, List<Integer>> solutions = new LinkedHashMap<>();
        if (allowedCounts.contains(0) && (targetScoreCents == null || targetScoreCents == 0)) {
            solutions.put("0:0", List.of());
        }
        int[] nodes = {0};
        for (int count : allowedCounts) {
            if (count <= 0 || count > questions.size()) {
                continue;
            }
            search(questions, count, 0, targetScoreCents, new ArrayList<>(), solutions, nodes);
            if (targetScoreCents != null && !solutions.isEmpty()) {
                break;
            }
        }
        return solutions;
    }

    private void search(
            List<BankQuestion> questions,
            int count,
            int start,
            Integer targetScoreCents,
            List<Integer> chosen,
            Map<String, List<Integer>> solutions,
            int[] nodes) {
        if (chosen.size() == count) {
            int sum = chosen.stream().mapToInt(index -> questions.get(index).scoreCents()).sum();
            if (targetScoreCents == null || sum == targetScoreCents) {
                solutions.putIfAbsent(count + ":" + sum, List.copyOf(chosen));
            }
            return;
        }
        if (nodes[0] >= MAX_SEARCH_NODES || solutions.size() >= MAX_SOLUTIONS) {
            return;
        }
        int needed = count - chosen.size();
        for (int index = start; index <= questions.size() - needed; index++) {
            nodes[0]++;
            chosen.add(index);
            search(questions, count, index + 1, targetScoreCents, chosen, solutions, nodes);
            chosen.remove(chosen.size() - 1);
            if (nodes[0] >= MAX_SEARCH_NODES || solutions.size() >= MAX_SOLUTIONS) {
                return;
            }
        }
    }

    private Map<Integer, Map<Integer, List<Integer>>> groupSolutions(
            Map<String, List<Integer>> solutions) {
        Map<Integer, Map<Integer, List<Integer>>> grouped = new HashMap<>();
        for (Map.Entry<String, List<Integer>> entry : solutions.entrySet()) {
            String[] parts = entry.getKey().split(":");
            grouped.computeIfAbsent(Integer.parseInt(parts[0]), ignored -> new HashMap<>())
                    .put(Integer.parseInt(parts[1]), entry.getValue());
        }
        return grouped;
    }

    private List<BankQuestion> loadBank(long courseId) {
        List<BankQuestion> questions = jdbcTemplate.query("""
                SELECT * FROM question
                WHERE course_id = ? AND status = 'ACTIVE' ORDER BY id
                """, (rs, rowNum) -> new BankQuestion(
                rs.getLong("id"), rs.getString("question_type"), rs.getString("choice_mode"),
                rs.getString("stem"), rs.getString("reference_answer"),
                rs.getBigDecimal("default_score").movePointRight(2).intValueExact(),
                new ArrayList<>()), courseId);
        if (questions.isEmpty()) {
            return questions;
        }
        Map<Long, BankQuestion> byId = new HashMap<>();
        questions.forEach(question -> byId.put(question.id(), question));
        String placeholders = String.join(",", Collections.nCopies(questions.size(), "?"));
        jdbcTemplate.query("""
                SELECT * FROM question_option
                WHERE question_id IN (%s) ORDER BY question_id, sort_order, id
                """.formatted(placeholders), rs -> {
            BankQuestion question = byId.get(rs.getLong("question_id"));
            if (question != null) {
                question.options().add(new OptionSnapshot(
                        rs.getString("option_key"), rs.getString("option_text"),
                        rs.getBoolean("is_correct"), rs.getInt("sort_order")));
            }
        }, questions.stream().map(BankQuestion::id).toArray());
        return questions;
    }

    private void validateRequest(PaperAssembleRequest request) {
        if (request == null || request.courseId() == null || request.courseId() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "courseId 必须为正整数");
        }
        if (request.title() == null || request.title().isBlank() || request.title().trim().length() > 200) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "试卷标题不能为空且不超过 200 字");
        }
        if (request.totalQuestionCount() == null
                || request.totalQuestionCount() < 1 || request.totalQuestionCount() > 200) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "totalQuestionCount 必须在 1–200 之间");
        }
        normalizeScore(request.totalScore());
        if (request.ratioRules() == null || request.ratioRules().isEmpty() || request.ratioRules().size() > 4) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "ratioRules 至少一条且最多四条");
        }
    }

    private Map<String, Map<String, BigDecimal>> validateRules(List<PaperRatioRuleInput> rules) {
        Map<String, Map<String, BigDecimal>> grouped = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (PaperRatioRuleInput rule : rules) {
            if (rule == null) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "ratioRules 不能包含空项");
            }
            String metric = upper(rule.metric());
            String type = upper(rule.questionType());
            if (!Set.of("QUESTION_COUNT", "SCORE").contains(metric)
                    || !Set.of("CHOICE", "SHORT_ANSWER").contains(type)) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "比例规则的 metric 或 questionType 不合法");
            }
            BigDecimal ratio = rule.targetRatio();
            if (ratio == null || ratio.compareTo(BigDecimal.ZERO) <= 0
                    || ratio.compareTo(BigDecimal.ONE) > 0 || ratio.stripTrailingZeros().scale() > 4) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "targetRatio 必须在 (0,1] 且最多四位小数");
            }
            if (!seen.add(metric + ":" + type)) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "同一口径下 questionType 不得重复");
            }
            grouped.computeIfAbsent(metric, ignored -> new LinkedHashMap<>())
                    .put(type, ratio.setScale(4, RoundingMode.UNNECESSARY));
        }
        grouped.forEach((metric, ratios) -> {
            BigDecimal sum = ratios.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            if (sum.compareTo(BigDecimal.ONE) != 0) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        metric + " 口径下各题型 targetRatio 之和必须为 1");
            }
        });
        return grouped;
    }

    private Map<String, Integer> splitIntegers(int total, Map<String, BigDecimal> ratios) {
        Map<String, Integer> result = new LinkedHashMap<>();
        Map<String, BigDecimal> fractions = new LinkedHashMap<>();
        int assigned = 0;
        for (Map.Entry<String, BigDecimal> entry : ratios.entrySet()) {
            BigDecimal exact = BigDecimal.valueOf(total).multiply(entry.getValue());
            int floor = exact.setScale(0, RoundingMode.FLOOR).intValueExact();
            result.put(entry.getKey(), floor);
            fractions.put(entry.getKey(), exact.subtract(BigDecimal.valueOf(floor)));
            assigned += floor;
        }
        List<String> order = new ArrayList<>(ratios.keySet());
        order.sort((left, right) -> fractions.get(right).compareTo(fractions.get(left)));
        for (int index = 0; index < total - assigned; index++) {
            String key = order.get(index % order.size());
            result.put(key, result.get(key) + 1);
        }
        return result;
    }

    private PaperHeader requirePaper(long paperId) {
        List<PaperHeader> rows = jdbcTemplate.query(
                "SELECT * FROM paper WHERE id = ?", (rs, rowNum) -> new PaperHeader(
                        rs.getLong("id"), rs.getLong("course_id"), rs.getString("title"),
                        rs.getString("description"), rs.getBigDecimal("total_score"),
                        rs.getString("status"), (Long) rs.getObject("created_by"),
                        rs.getTimestamp("created_at"), rs.getTimestamp("updated_at")), paperId);
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "试卷不存在");
        }
        return rows.get(0);
    }

    private BigDecimal actualRatio(long paperId, String metric, String type) {
        Map<String, Object> row = jdbcTemplate.queryForMap("""
                SELECT
                    SUM(CASE WHEN question_type = ? THEN 1 ELSE 0 END) AS target_count,
                    COUNT(*) AS total_count,
                    SUM(CASE WHEN question_type = ? THEN score ELSE 0 END) AS target_score,
                    SUM(score) AS total_score
                FROM paper_question WHERE paper_id = ?
                """, type, type, paperId);
        BigDecimal target = decimal("QUESTION_COUNT".equals(metric)
                ? row.get("target_count") : row.get("target_score"));
        BigDecimal total = decimal("QUESTION_COUNT".equals(metric)
                ? row.get("total_count") : row.get("total_score"));
        if (total.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        }
        return target.divide(total, 4, RoundingMode.HALF_UP);
    }

    private static BigDecimal normalizeScore(BigDecimal score) {
        if (score == null || score.compareTo(BigDecimal.ZERO) <= 0
                || score.stripTrailingZeros().scale() > 2
                || score.compareTo(new BigDecimal("999999.99")) > 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "totalScore 必须大于 0 且最多两位小数");
        }
        return score.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static BigDecimal cents(int value) {
        return BigDecimal.valueOf(value, 2);
    }

    private static BigDecimal decimal(Object value) {
        return value == null ? BigDecimal.ZERO
                : value instanceof BigDecimal decimal ? decimal : new BigDecimal(value.toString());
    }

    private static String upper(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private record RuleRow(String metric, String questionType, BigDecimal targetRatio) {
    }

    private record PaperHeader(
            long id,
            long courseId,
            String title,
            String description,
            BigDecimal totalScore,
            String status,
            Long createdBy,
            java.sql.Timestamp createdAt,
            java.sql.Timestamp updatedAt) {
    }

    private record OptionSnapshot(
            String optionKey,
            String optionText,
            boolean isCorrect,
            int sortOrder) {
    }

    private record BankQuestion(
            long id,
            String type,
            String choiceMode,
            String stem,
            String referenceAnswer,
            int scoreCents,
            List<OptionSnapshot> options) {
    }
}
