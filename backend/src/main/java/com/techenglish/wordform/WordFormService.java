package com.techenglish.wordform;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Deterministic word-form drills: no AI, no external calls. The bank is fixed
 * and answer matching is exact after normalising case, whitespace and curly
 * apostrophes, so immediate per-item feedback is cheap and reliable.
 *
 * <p>Sessions are resumable: every answer is written to
 * {@code word_form_session_item} and cumulative progress to
 * {@code word_form_progress}. The mistake book is derived from progress
 * ({@code everWrong && consecutiveCorrect < 2}), so it clears automatically
 * after two consecutive correct answers.
 */
@Service
@RequiredArgsConstructor
public class WordFormService {

    private static final int DEFAULT_COUNT = 10;
    private static final int MIN_COUNT = 5;
    private static final int MAX_COUNT = 30;
    private static final int MISTAKE_CLEAR_STREAK = 2;

    private final WordFormItemRepository itemRepository;
    private final WordFormSessionRepository sessionRepository;
    private final WordFormSessionItemRepository sessionItemRepository;
    private final WordFormProgressRepository progressRepository;
    private final ObjectMapper objectMapper;

    // ---- Read -------------------------------------------------------------

    public WordFormDtos.OverviewResponse overview(Long userId, Integer level) {
        WordFormLevels.validate(level);
        List<WordFormItem> allItems = itemRepository.findByDeletedOrderByIdAsc(0);
        List<WordFormItem> items = level == null
                ? allItems
                : allItems.stream().filter(item -> item.getLevel() == level).toList();
        Map<Long, WordFormProgress> progress = progressByItem(userId);

        int answeredCount = 0;
        int correctCount = 0;
        int mistakeCount = 0;
        for (WordFormItem item : items) {
            WordFormProgress value = progress.get(item.getId());
            if (value == null) {
                continue;
            }
            answeredCount += value.getAttempts();
            correctCount += value.getCorrectCount();
            if (isMistake(value)) {
                mistakeCount++;
            }
        }

        List<WordFormDtos.CategoryDto> categories = new ArrayList<>();
        for (WordFormCategory category : WordFormCategory.values()) {
            List<WordFormItem> categoryItems = items.stream()
                    .filter(item -> item.getCategory() == category)
                    .toList();
            int categoryAnswered = 0;
            int categoryCorrect = 0;
            int categoryMistakes = 0;
            for (WordFormItem item : categoryItems) {
                WordFormProgress value = progress.get(item.getId());
                if (value == null) {
                    continue;
                }
                categoryAnswered += value.getAttempts();
                categoryCorrect += value.getCorrectCount();
                if (isMistake(value)) {
                    categoryMistakes++;
                }
            }
            categories.add(new WordFormDtos.CategoryDto(
                    category.name(),
                    category.getLabel(),
                    category.getGroup(),
                    category.getDescription(),
                    categoryItems.size(),
                    categoryAnswered,
                    categoryCorrect,
                    percent(categoryCorrect, categoryAnswered),
                    categoryMistakes));
        }

        List<WordFormDtos.LevelDto> levels = new ArrayList<>();
        for (int value = WordFormLevels.MIN; value <= WordFormLevels.MAX; value++) {
            int levelValue = value;
            int itemCount = (int) allItems.stream()
                    .filter(item -> item.getLevel() == levelValue)
                    .count();
            levels.add(new WordFormDtos.LevelDto(value, WordFormLevels.label(value), itemCount));
        }

        Instant startOfDay = LocalDate.now(ZoneId.systemDefault())
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant();
        int todayAnswered = sessionRepository
                .findByUserIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(userId, startOfDay)
                .stream()
                .mapToInt(WordFormSession::getAnsweredCount)
                .sum();

        WordFormDtos.UnfinishedSessionDto unfinished = sessionRepository
                .findFirstByUserIdAndFinishedAtIsNullOrderByCreatedAtDesc(userId)
                .map(this::toUnfinished)
                .orElse(null);

        List<WordFormDtos.SessionSummaryDto> recent = sessionRepository
                .findTop6ByUserIdAndFinishedAtIsNotNullOrderByFinishedAtDesc(userId)
                .stream()
                .map(this::toSummary)
                .toList();

        return new WordFormDtos.OverviewResponse(
                items.size(),
                answeredCount,
                correctCount,
                percent(correctCount, answeredCount),
                mistakeCount,
                todayAnswered,
                level,
                levels,
                categories,
                unfinished,
                recent);
    }

    public WordFormDtos.SessionDetail detail(Long userId, Long sessionId) {
        WordFormSession session = requireOwnedSession(userId, sessionId);
        List<WordFormSessionItem> rows = sessionItemRepository
                .findBySessionIdOrderByPositionAsc(sessionId);
        Map<Long, WordFormItem> items = itemsById(rows);
        List<WordFormDtos.QuestionView> questions = rows.stream()
                .map(row -> toQuestionView(row, requireItem(items, row.getItemId())))
                .toList();
        return new WordFormDtos.SessionDetail(
                session.getId(),
                session.getMode().name(),
                session.getMode().getLabel(),
                categoryCode(session.getCategory()),
                categoryLabel(session.getCategory()),
                session.getLevel(),
                WordFormLevels.label(session.getLevel()),
                session.getTotalQuestions(),
                session.getAnsweredCount(),
                session.getCorrectCount(),
                session.getFinishedAt() != null,
                session.getCreatedAt(),
                questions);
    }

    // ---- Start ------------------------------------------------------------

    @Transactional
    public WordFormDtos.StartResponse start(Long userId, WordFormDtos.StartRequest request) {
        WordFormMode mode = parseMode(request.mode());
        WordFormLevels.validate(request.level());
        WordFormCategory category = null;
        if (mode == WordFormMode.CATEGORY) {
            category = requireCategory(request.category());
        } else if (mode == WordFormMode.MISTAKE && request.category() != null
                && !request.category().isBlank()) {
            category = requireCategory(request.category());
        }

        int count = request.count() == null
                ? DEFAULT_COUNT
                : Math.max(MIN_COUNT, Math.min(MAX_COUNT, request.count()));
        WordFormCategory categoryFilter = category;
        Map<Long, WordFormProgress> progress = progressByItem(userId);
        List<WordFormItem> candidates = itemRepository.findByDeletedOrderByIdAsc(0).stream()
                .filter(item -> request.level() == null || item.getLevel() == request.level())
                .filter(item -> categoryFilter == null || item.getCategory() == categoryFilter)
                .filter(item -> mode != WordFormMode.MISTAKE || isMistake(progress.get(item.getId())))
                .toList();
        if (candidates.isEmpty()) {
            throw ApiException.badRequest("WORD_FORM_EMPTY", "该范围暂无可练题目");
        }

        List<WordFormItem> picked = switch (mode) {
            case MIXED -> pickBalanced(candidates, count, progress);
            case MISTAKE -> pickWeakest(candidates, count, progress);
            case CATEGORY -> pickLeastPracticed(candidates, count, progress);
        };
        WordFormSession session = new WordFormSession();
        session.setUserId(userId);
        session.setMode(mode);
        session.setCategory(category);
        session.setLevel(request.level());
        session.setTotalQuestions(picked.size());
        sessionRepository.save(session);

        int position = 0;
        List<WordFormSessionItem> rows = new ArrayList<>();
        for (WordFormItem item : picked) {
            WordFormSessionItem row = new WordFormSessionItem();
            row.setSessionId(session.getId());
            row.setItemId(item.getId());
            row.setPosition(position++);
            rows.add(row);
        }
        sessionItemRepository.saveAll(rows);
        return new WordFormDtos.StartResponse(session.getId(), picked.size());
    }

    // ---- Answer -----------------------------------------------------------

    @Transactional
    public WordFormDtos.AnswerResponse answer(Long userId, Long sessionId,
                                              WordFormDtos.AnswerRequest request) {
        WordFormSession session = requireOwnedSession(userId, sessionId);
        if (session.getFinishedAt() != null) {
            throw ApiException.conflict("WORD_FORM_SESSION_FINISHED", "本次练习已结算");
        }
        WordFormSessionItem row = sessionItemRepository
                .findBySessionIdAndItemId(sessionId, request.itemId())
                .orElseThrow(() -> ApiException.notFound("WORD_FORM_ITEM_NOT_FOUND",
                        "题目不在本次练习中"));
        WordFormItem item = requireItem(request.itemId());

        // Double-click / retried request: return the stored verdict without
        // counting the attempt twice.
        if (row.getAnsweredAt() != null) {
            return answerResponse(item, Boolean.TRUE.equals(row.getCorrect()), session);
        }

        String given = request.answer() == null ? "" : request.answer().strip();
        if (given.length() > 120) {
            throw ApiException.badRequest("WORD_FORM_ANSWER_TOO_LONG", "答案不能超过 120 个字符");
        }
        boolean correct = matches(item, given);
        row.setAnswer(given.isEmpty() ? null : given);
        row.setCorrect(correct);
        row.setAnsweredAt(Instant.now());
        sessionItemRepository.save(row);

        session.setAnsweredCount(session.getAnsweredCount() + 1);
        if (correct) {
            session.setCorrectCount(session.getCorrectCount() + 1);
        }
        sessionRepository.save(session);
        updateProgress(userId, item, correct);
        return answerResponse(item, correct, session);
    }

    // ---- Finish -----------------------------------------------------------

    @Transactional
    public WordFormDtos.SessionResult finish(Long userId, Long sessionId) {
        WordFormSession session = requireOwnedSession(userId, sessionId);
        if (session.getFinishedAt() == null) {
            session.setFinishedAt(Instant.now());
            sessionRepository.save(session);
        }
        List<WordFormSessionItem> rows = sessionItemRepository
                .findBySessionIdOrderByPositionAsc(sessionId);
        Map<Long, WordFormItem> items = itemsById(rows);

        List<WordFormDtos.ResultItemDto> results = new ArrayList<>();
        Map<WordFormCategory, int[]> byCategory = new EnumMap<>(WordFormCategory.class);
        for (WordFormSessionItem row : rows) {
            WordFormItem item = requireItem(items, row.getItemId());
            boolean correct = Boolean.TRUE.equals(row.getCorrect());
            results.add(new WordFormDtos.ResultItemDto(
                    item.getId(),
                    item.getCategory().name(),
                    item.getCategory().getLabel(),
                    item.getPrompt(),
                    item.getHint(),
                    parseStringList(item.getOptionsJson()),
                    row.getAnswer(),
                    item.getAnswer(),
                    correct,
                    item.getExplanation(),
                    item.getExampleEn()));
            int[] counts = byCategory.computeIfAbsent(item.getCategory(), key -> new int[2]);
            counts[0]++;
            if (correct) {
                counts[1]++;
            }
        }

        List<WordFormDtos.CategoryResultDto> categoryResults = new ArrayList<>();
        for (WordFormCategory category : WordFormCategory.values()) {
            int[] counts = byCategory.get(category);
            if (counts != null) {
                categoryResults.add(new WordFormDtos.CategoryResultDto(
                        category.name(), category.getLabel(), counts[0], counts[1]));
            }
        }

        long duration = session.getFinishedAt() == null
                ? 0
                : Math.max(0, Duration.between(session.getCreatedAt(), session.getFinishedAt()).getSeconds());
        return new WordFormDtos.SessionResult(
                session.getId(),
                session.getMode().name(),
                session.getMode().getLabel(),
                categoryCode(session.getCategory()),
                categoryLabel(session.getCategory()),
                session.getLevel(),
                WordFormLevels.label(session.getLevel()),
                session.getTotalQuestions(),
                session.getAnsweredCount(),
                session.getCorrectCount(),
                percent(session.getCorrectCount(), session.getTotalQuestions()),
                duration,
                categoryResults,
                results);
    }

    // ---- Selection --------------------------------------------------------

    private List<WordFormItem> pickLeastPracticed(List<WordFormItem> candidates, int count,
                                                  Map<Long, WordFormProgress> progress) {
        List<WordFormItem> pool = new ArrayList<>(candidates);
        Collections.shuffle(pool, ThreadLocalRandom.current());
        pool.sort(Comparator
                .comparingInt((WordFormItem item) -> attemptsOf(progress.get(item.getId())))
                .thenComparing(item -> lastPracticedOf(progress.get(item.getId())),
                        Comparator.nullsFirst(Comparator.naturalOrder())));
        return pool.stream().limit(count).toList();
    }

    private List<WordFormItem> pickWeakest(List<WordFormItem> candidates, int count,
                                           Map<Long, WordFormProgress> progress) {
        List<WordFormItem> pool = new ArrayList<>(candidates);
        Collections.shuffle(pool, ThreadLocalRandom.current());
        pool.sort(Comparator
                .comparingInt((WordFormItem item) -> streakOf(progress.get(item.getId())))
                .thenComparing(Comparator.comparingInt(
                        (WordFormItem item) -> attemptsOf(progress.get(item.getId()))).reversed())
                .thenComparing(item -> lastPracticedOf(progress.get(item.getId())),
                        Comparator.nullsFirst(Comparator.naturalOrder())));
        return pool.stream().limit(count).toList();
    }

    /** Round-robin across categories so a mixed session does not cluster. */
    private List<WordFormItem> pickBalanced(List<WordFormItem> candidates, int count,
                                            Map<Long, WordFormProgress> progress) {
        Map<WordFormCategory, List<WordFormItem>> buckets = new EnumMap<>(WordFormCategory.class);
        for (WordFormItem item : candidates) {
            buckets.computeIfAbsent(item.getCategory(), key -> new ArrayList<>()).add(item);
        }
        for (List<WordFormItem> bucket : buckets.values()) {
            Collections.shuffle(bucket, ThreadLocalRandom.current());
            bucket.sort(Comparator.comparingInt(
                    item -> attemptsOf(progress.get(item.getId()))));
        }
        List<WordFormItem> picked = new ArrayList<>();
        boolean added = true;
        while (picked.size() < count && added) {
            added = false;
            for (WordFormCategory category : WordFormCategory.values()) {
                List<WordFormItem> bucket = buckets.get(category);
                if (bucket != null && !bucket.isEmpty() && picked.size() < count) {
                    picked.add(bucket.remove(0));
                    added = true;
                }
            }
        }
        return picked;
    }

    // ---- Grading / progress ----------------------------------------------

    private boolean matches(WordFormItem item, String given) {
        String normalized = normalize(given);
        if (normalized.isEmpty()) {
            return false;
        }
        List<String> options = parseStringList(item.getOptionsJson());
        List<String> accepted = options.isEmpty()
                ? parseStringList(item.getAcceptedJson())
                : options;
        if (accepted.isEmpty()) {
            accepted = List.of(item.getAnswer());
        }
        return accepted.stream().map(this::normalize).anyMatch(normalized::equals);
    }

    private void updateProgress(Long userId, WordFormItem item, boolean correct) {
        WordFormProgress progress = progressRepository
                .findByUserIdAndItemId(userId, item.getId())
                .orElseGet(() -> {
                    WordFormProgress created = new WordFormProgress();
                    created.setUserId(userId);
                    created.setItemId(item.getId());
                    return created;
                });
        progress.setAttempts(progress.getAttempts() + 1);
        if (correct) {
            progress.setCorrectCount(progress.getCorrectCount() + 1);
            progress.setConsecutiveCorrect(progress.getConsecutiveCorrect() + 1);
        } else {
            progress.setConsecutiveCorrect(0);
            progress.setEverWrong(true);
        }
        progress.setLastCorrect(correct);
        progress.setLastPracticedAt(Instant.now());
        progressRepository.save(progress);
    }

    private boolean isMistake(WordFormProgress progress) {
        return progress != null
                && progress.isEverWrong()
                && progress.getConsecutiveCorrect() < MISTAKE_CLEAR_STREAK;
    }

    // ---- Helpers ----------------------------------------------------------

    private WordFormDtos.AnswerResponse answerResponse(WordFormItem item, boolean correct,
                                                       WordFormSession session) {
        return new WordFormDtos.AnswerResponse(
                item.getId(),
                correct,
                item.getAnswer(),
                item.getExplanation(),
                item.getExampleEn(),
                session.getAnsweredCount(),
                session.getCorrectCount());
    }

    private WordFormDtos.QuestionView toQuestionView(WordFormSessionItem row, WordFormItem item) {
        boolean answered = row.getAnsweredAt() != null;
        return new WordFormDtos.QuestionView(
                item.getId(),
                item.getCategory().name(),
                item.getCategory().getLabel(),
                item.getLevel(),
                WordFormLevels.label(item.getLevel()),
                item.getPrompt(),
                item.getHint(),
                parseStringList(item.getOptionsJson()),
                answered,
                row.getAnswer(),
                row.getCorrect(),
                answered ? item.getAnswer() : null,
                answered ? item.getExplanation() : null,
                answered ? item.getExampleEn() : null);
    }

    private WordFormDtos.UnfinishedSessionDto toUnfinished(WordFormSession session) {
        return new WordFormDtos.UnfinishedSessionDto(
                session.getId(),
                session.getMode().name(),
                session.getMode().getLabel(),
                categoryCode(session.getCategory()),
                categoryLabel(session.getCategory()),
                session.getAnsweredCount(),
                session.getTotalQuestions());
    }

    private WordFormDtos.SessionSummaryDto toSummary(WordFormSession session) {
        return new WordFormDtos.SessionSummaryDto(
                session.getId(),
                session.getMode().name(),
                session.getMode().getLabel(),
                categoryCode(session.getCategory()),
                categoryLabel(session.getCategory()),
                session.getTotalQuestions(),
                session.getCorrectCount(),
                percent(session.getCorrectCount(), session.getTotalQuestions()),
                session.getCreatedAt());
    }

    private Map<Long, WordFormProgress> progressByItem(Long userId) {
        return progressRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(WordFormProgress::getItemId, Function.identity(),
                        (first, duplicate) -> first));
    }

    private Map<Long, WordFormItem> itemsById(List<WordFormSessionItem> rows) {
        Set<Long> ids = rows.stream().map(WordFormSessionItem::getItemId).collect(Collectors.toSet());
        return itemRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(WordFormItem::getId, Function.identity(),
                        (first, duplicate) -> first));
    }

    private WordFormItem requireItem(Map<Long, WordFormItem> items, Long itemId) {
        WordFormItem item = items.get(itemId);
        if (item == null) {
            throw ApiException.notFound("WORD_FORM_ITEM_NOT_FOUND", "题目不存在");
        }
        return item;
    }

    private WordFormItem requireItem(Long itemId) {
        return itemRepository.findById(itemId)
                .orElseThrow(() -> ApiException.notFound("WORD_FORM_ITEM_NOT_FOUND", "题目不存在"));
    }

    private WordFormSession requireOwnedSession(Long userId, Long sessionId) {
        return sessionRepository.findByIdAndUserId(sessionId, userId)
                .orElseThrow(() -> ApiException.notFound("WORD_FORM_SESSION_NOT_FOUND", "练习不存在"));
    }

    private WordFormMode parseMode(String code) {
        return WordFormMode.fromCode(code)
                .orElseThrow(() -> ApiException.badRequest("WORD_FORM_MODE_INVALID", "训练模式不合法"));
    }

    private WordFormCategory requireCategory(String code) {
        return WordFormCategory.fromCode(code)
                .orElseThrow(() -> ApiException.badRequest("WORD_FORM_CATEGORY_INVALID", "分类不合法"));
    }

    private List<String> parseStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> values = objectMapper.readValue(json, new TypeReference<>() {
            });
            return values == null ? List.of() : values;
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot parse word-form JSON list", ex);
        }
    }

    private String normalize(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value, Normalizer.Form.NFC)
                .replace('\u2018', '\'')
                .replace('\u2019', '\'')
                .strip()
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }

    private int percent(int correct, int total) {
        return total <= 0 ? 0 : (int) Math.round(correct * 100.0 / total);
    }

    private int attemptsOf(WordFormProgress progress) {
        return progress == null ? 0 : progress.getAttempts();
    }

    private int streakOf(WordFormProgress progress) {
        return progress == null ? 0 : progress.getConsecutiveCorrect();
    }

    private Instant lastPracticedOf(WordFormProgress progress) {
        return progress == null ? null : progress.getLastPracticedAt();
    }

    private String categoryCode(WordFormCategory category) {
        return category == null ? null : category.name();
    }

    private String categoryLabel(WordFormCategory category) {
        return category == null ? null : category.getLabel();
    }
}
