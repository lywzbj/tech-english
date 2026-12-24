package com.techenglish.vocabulary;

import com.techenglish.common.ApiException;
import com.techenglish.dictionary.DictionaryDtos;
import com.techenglish.dictionary.DictionaryProvider;
import com.techenglish.plan.LearningEventService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class VocabularyService {

    /** 离线词库释义形如「n. 苹果；苹果树」，与前端词条详情的拆分规则保持一致。 */
    private static final Pattern SENSE_POS = Pattern.compile(
            "^([A-Za-z]+\\.(?:\\s*[&/,]\\s*[A-Za-z]+\\.)*)\\s+(.+)$", Pattern.DOTALL);
    private static final int MAX_POS_CHARS = 20;
    private static final int MAX_PHONETIC_CHARS = 80;
    private static final String DICTIONARY_DOMAIN = "OFFLINE";

    private final VocabEntryRepository entryRepository;
    private final UserVocabRepository userVocabRepository;
    private final VocabReviewRepository reviewRepository;
    private final SrsScheduler srsScheduler;
    private final LearningEventService learningEventService;
    private final DictionaryProvider dictionaryProvider;

    @Transactional
    public VocabularyDtos.DueResponse due(Long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        Instant now = Instant.now();
        long dueCount = userVocabRepository.countByUserIdAndNextReviewAtLessThanEqual(userId, now);
        List<UserVocab> due = userVocabRepository
                .findByUserIdAndNextReviewAtLessThanEqualOrderByNextReviewAtAsc(
                        userId, now, PageRequest.of(0, safeLimit));
        Map<Long, VocabEntry> entries = entryRepository.findAllById(
                        due.stream().map(UserVocab::getVocabId).toList())
                .stream().collect(Collectors.toMap(VocabEntry::getId, Function.identity()));
        List<VocabularyDtos.VocabCard> cards = due.stream()
                .filter(item -> entries.containsKey(item.getVocabId()))
                .map(item -> toCard(item, entries.get(item.getVocabId())))
                .toList();
        return new VocabularyDtos.DueResponse(dueCount, cards);
    }

    /**
     * PC 复习队列：把已到期（含从未复习）与 24 小时内即将遗忘的单词一起推给用户，
     * 已到期的排在前面，提前复习也会正常按评分推进 SRS。
     */
    @Transactional(readOnly = true)
    public VocabularyDtos.ReviewQueueResponse reviewQueue(Long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        Instant now = Instant.now();
        Instant soon = now.plus(24, ChronoUnit.HOURS);
        long dueCount = userVocabRepository.countByUserIdAndNextReviewAtLessThanEqual(userId, now);
        long upcomingCount = userVocabRepository
                .countByUserIdAndNextReviewAtGreaterThanAndNextReviewAtLessThanEqual(userId, now, soon);
        long neverReviewed = userVocabRepository.countByUserIdAndLastReviewedAtIsNull(userId);

        List<UserVocab> items = new ArrayList<>(userVocabRepository
                .findByUserIdAndNextReviewAtLessThanEqualOrderByNextReviewAtAsc(
                        userId, now, PageRequest.of(0, safeLimit)));
        if (items.size() < safeLimit) {
            items.addAll(userVocabRepository
                    .findByUserIdAndNextReviewAtGreaterThanAndNextReviewAtLessThanEqualOrderByNextReviewAtAsc(
                            userId, now, soon, PageRequest.of(0, safeLimit - items.size())));
        }
        Map<Long, VocabEntry> entries = entryRepository.findAllById(
                        items.stream().map(UserVocab::getVocabId).toList())
                .stream().collect(Collectors.toMap(VocabEntry::getId, Function.identity()));
        List<VocabularyDtos.VocabCard> cards = items.stream()
                .filter(item -> entries.containsKey(item.getVocabId()))
                .map(item -> toCard(item, entries.get(item.getVocabId())))
                .toList();
        return new VocabularyDtos.ReviewQueueResponse(dueCount, upcomingCount, neverReviewed, cards);
    }

    @Transactional
    public VocabularyDtos.VocabularyListResponse list(Long userId) {
        List<UserVocab> items = userVocabRepository.findByUserIdOrderByNextReviewAtAsc(userId);
        Map<Long, VocabEntry> entries = entryRepository.findAllById(
                        items.stream().map(UserVocab::getVocabId).toList())
                .stream().collect(Collectors.toMap(VocabEntry::getId, Function.identity()));
        List<VocabularyDtos.VocabCard> cards = items.stream()
                .filter(item -> entries.containsKey(item.getVocabId()))
                .map(item -> toCard(item, entries.get(item.getVocabId())))
                .sorted(Comparator.comparing(VocabularyDtos.VocabCard::status)
                        .thenComparing(VocabularyDtos.VocabCard::lemma))
                .toList();
        long due = userVocabRepository.countByUserIdAndNextReviewAtLessThanEqual(userId, Instant.now());
        return new VocabularyDtos.VocabularyListResponse(cards.size(), due, cards);
    }

    @Transactional
    public VocabularyDtos.ReviewResponse review(Long userId, Long userVocabId, int rating) {
        if (rating < 0 || rating > 3) {
            throw ApiException.badRequest("INVALID_RATING", "评分必须是 0 到 3");
        }
        UserVocab item = userVocabRepository.findByIdAndUserId(userVocabId, userId)
                .orElseThrow(() -> ApiException.notFound("VOCAB_NOT_FOUND", "生词不存在"));
        int intervalBefore = item.getIntervalDays();
        srsScheduler.apply(item, rating);
        item.setStatus(srsScheduler.status(item, rating));
        item.setLastReviewedAt(Instant.now());
        item.setNextReviewAt(Instant.now().plus(item.getIntervalDays(), ChronoUnit.DAYS));
        userVocabRepository.save(item);

        VocabReview review = new VocabReview();
        review.setUserId(userId);
        review.setUserVocabId(item.getId());
        review.setRating(rating);
        review.setIntervalBefore(intervalBefore);
        review.setIntervalAfter(item.getIntervalDays());
        review.setReviewedAt(Instant.now());
        reviewRepository.save(review);

        learningEventService.record(userId, "VOCAB_REVIEW", "USER_VOCAB", item.getId(),
                Map.of("rating", rating, "intervalDays", item.getIntervalDays()));

        long remaining = userVocabRepository.countByUserIdAndNextReviewAtLessThanEqual(userId, Instant.now());
        return new VocabularyDtos.ReviewResponse(
                item.getId(),
                item.getNextReviewAt().toString(),
                item.getIntervalDays(),
                item.getStatus().name(),
                remaining
        );
    }

    @Transactional
    public VocabularyDtos.VocabCard add(Long userId, VocabularyDtos.AddVocabRequest request) {
        String lemma = request.lemma().trim();
        VocabEntry entry = entryRepository.findByLemmaIgnoreCase(lemma)
                .map(this::enrichExistingEntry)
                .orElseGet(() -> createEntry(lemma, request));
        UserVocab item = userVocabRepository.findByUserIdAndVocabId(userId, entry.getId())
                .orElseGet(() -> {
                    UserVocab created = new UserVocab();
                    created.setUserId(userId);
                    created.setVocabId(entry.getId());
                    created.setStatus(VocabStatus.NEW);
                    created.setNextReviewAt(Instant.now());
                    return created;
                });
        if (request.contextSentence() != null && !request.contextSentence().isBlank()) {
            item.setContextSentence(request.contextSentence().trim());
        }
        item = userVocabRepository.save(item);
        String origin = request.origin() == null || request.origin().isBlank()
                ? "reading" : request.origin().trim();
        Map<String, Object> payload = new HashMap<>();
        payload.put("lemma", entry.getLemma());
        payload.put("origin", origin);
        if (request.sourceDoc() != null && !request.sourceDoc().isBlank()) {
            payload.put("sourceDoc", request.sourceDoc().trim());
        }
        learningEventService.record(userId, "VOCAB_ADDED", "VOCAB", entry.getId(), payload);
        return toCard(item, entry);
    }

    /**
     * Post-reading settlement import: add many words in one transaction. Items that
     * are already in the deck are merged silently (alreadyInDeck=true) so the sheet
     * can tick everything and the server decides what counts as new.
     */
    @Transactional
    public VocabularyDtos.BatchAddResponse batchAdd(Long userId, VocabularyDtos.BatchAddRequest request) {
        List<VocabularyDtos.AddVocabRequest> items =
                request.items() == null ? List.of() : request.items();
        List<VocabularyDtos.BatchItemResult> results = new ArrayList<>();
        int added = 0;
        int already = 0;
        for (VocabularyDtos.AddVocabRequest item : items) {
            boolean preExisting = inDeck(userId, item.lemma());
            VocabularyDtos.VocabCard card = add(userId, item);
            if (preExisting) {
                already++;
            } else {
                added++;
            }
            results.add(new VocabularyDtos.BatchItemResult(
                    card.lemma(), card.userVocabId(), card.vocabId(), preExisting,
                    card.status(), card.intervalDays()));
        }
        return new VocabularyDtos.BatchAddResponse(items.size(), added, already, results);
    }

    @Transactional(readOnly = true)
    public boolean inDeck(Long userId, String lemma) {
        return entryRepository.findByLemmaIgnoreCase(lemma.trim())
                .flatMap(entry -> userVocabRepository.findByUserIdAndVocabId(userId, entry.getId()))
                .isPresent();
    }

    @Transactional(readOnly = true)
    public VocabularyDtos.LookupResponse lookup(Long userId, String lemma) {
        String word = lemma == null ? "" : lemma.trim();
        Optional<VocabEntry> existing = entryRepository.findByLemmaIgnoreCase(word);
        if (existing.isPresent()) {
            VocabEntry entry = existing.get();
            boolean inDeck = userVocabRepository.findByUserIdAndVocabId(userId, entry.getId()).isPresent();
            // 已入库的词也要尽量带上在线词典的扩展信息（复习卡片、查词弹窗展示用）。
            DictionaryDtos.Entry dictionaryEntry = findDictionaryEntry(entry.getLemma()).orElse(null);
            DictionaryData dict = dictionaryEntry == null ? null : toDictionaryData(dictionaryEntry);
            DictionaryExtras extras = DictionaryExtras.of(dictionaryEntry);
            return new VocabularyDtos.LookupResponse(
                    entry.getId(),
                    entry.getLemma(),
                    firstNonBlank(entry.getPos(), dict == null ? "" : dict.pos()),
                    firstNonBlank(entry.getPhonetic(), dict == null ? "" : dict.phonetic()),
                    trimToEmpty(entry.getDefinitionEn()),
                    firstNonBlank(entry.getDefinitionZh(), dict == null ? "" : dict.definitionZh()),
                    sensesOf(dictionaryEntry),
                    entry.getExampleEn(),
                    entry.getExampleZh(),
                    entry.getCategory(),
                    entry.getDomain(),
                    inDeck,
                    extras.provider(),
                    extras.examTypes(),
                    extras.wordForms(),
                    extras.phrases(),
                    extras.synonyms()
            );
        }
        DictionaryDtos.Entry dictionaryEntry = findDictionaryEntry(word)
                .orElseThrow(() -> ApiException.notFound("WORD_NOT_FOUND", "词库中暂时没有这个词"));
        DictionaryData dict = toDictionaryData(dictionaryEntry);
        DictionaryExtras extras = DictionaryExtras.of(dictionaryEntry);
        return new VocabularyDtos.LookupResponse(
                null,
                dictionaryEntry.word(),
                dict.pos(),
                dict.phonetic(),
                "",
                dict.definitionZh(),
                sensesOf(dictionaryEntry),
                null,
                null,
                "GENERAL",
                DICTIONARY_DOMAIN,
                false,
                extras.provider(),
                extras.examTypes(),
                extras.wordForms(),
                extras.phrases(),
                extras.synonyms()
        );
    }

    /**
     * Creates a word entry for a word outside the curated seed vocabulary.
     * Definitions come from the offline dictionary first (falling back to any
     * client-supplied definition, e.g. an AI explanation in reading); when the
     * dictionary is unavailable an empty definition is still accepted so that
     * collecting a word never blocks on lookup.
     */
    private VocabEntry createEntry(String lemma, VocabularyDtos.AddVocabRequest request) {
        DictionaryData dict = readDictionary(lemma);
        VocabEntry entry = new VocabEntry();
        entry.setLemma(lemma);
        entry.setPos(firstNonBlank(request.pos(), dict == null ? "" : dict.pos()));
        entry.setPhonetic(dict == null ? "" : dict.phonetic());
        entry.setDefinitionEn(trimToEmpty(request.definitionEn()));
        entry.setDefinitionZh(firstNonBlank(request.definitionZh(), dict == null ? "" : dict.definitionZh()));
        entry.setCategory("GENERAL");
        entry.setDomain(dict == null ? "READING" : DICTIONARY_DOMAIN);
        entry.setSource(request.origin() == null || request.origin().isBlank()
                ? "READING" : request.origin().trim());
        return entryRepository.save(entry);
    }

    /**
     * Older reading/practice-sourced entries may have empty definitions. Fill any
     * gaps from the offline dictionary without touching the learner's SRS state.
     */
    private VocabEntry enrichExistingEntry(VocabEntry entry) {
        if (!hasDictionaryGap(entry)) {
            return entry;
        }
        DictionaryData dict = readDictionary(entry.getLemma());
        if (dict == null) {
            return entry;
        }
        boolean changed = false;
        if (isBlank(entry.getPos()) && !dict.pos().isEmpty()) {
            entry.setPos(dict.pos());
            changed = true;
        }
        if (isBlank(entry.getPhonetic()) && !dict.phonetic().isEmpty()) {
            entry.setPhonetic(dict.phonetic());
            changed = true;
        }
        if (isBlank(entry.getDefinitionZh()) && !dict.definitionZh().isEmpty()) {
            entry.setDefinitionZh(dict.definitionZh());
            changed = true;
        }
        return changed ? entryRepository.save(entry) : entry;
    }

    private Optional<DictionaryDtos.Entry> findDictionaryEntry(String lemma) {
        if (isBlank(lemma) || !dictionaryProvider.isAvailable()) {
            return Optional.empty();
        }
        try {
            return dictionaryProvider.findByWord(lemma);
        } catch (RuntimeException ex) {
            // 词典故障不应阻塞收词 / 查询降级到「词库没有」。
            return Optional.empty();
        }
    }

    private DictionaryData readDictionary(String lemma) {
        return findDictionaryEntry(lemma).map(VocabularyService::toDictionaryData).orElse(null);
    }

    private static DictionaryData toDictionaryData(DictionaryDtos.Entry entry) {
        Set<String> posParts = new LinkedHashSet<>();
        List<String> definitions = new ArrayList<>();
        if (entry.senses() != null) {
            for (DictionaryDtos.Sense sense : entry.senses()) {
                if (sense == null || sense.text() == null) {
                    continue;
                }
                String text = sense.text().trim();
                if (text.isEmpty()) {
                    continue;
                }
                Matcher matcher = SENSE_POS.matcher(text);
                if (matcher.matches()) {
                    posParts.add(matcher.group(1).trim());
                    definitions.add(matcher.group(2).trim());
                } else {
                    definitions.add(text);
                }
            }
        }
        return new DictionaryData(
                truncate(String.join("/", posParts), MAX_POS_CHARS),
                String.join(" | ", definitions),
                dictionaryPhonetic(entry));
    }

    private static String dictionaryPhonetic(DictionaryDtos.Entry entry) {
        String raw = firstNonBlank(entry.phoneticUk(), entry.phoneticUs());
        if (raw.isEmpty() && entry.phonetics() != null) {
            raw = entry.phonetics().stream()
                    .filter(value -> value != null && !value.isBlank())
                    .map(String::trim)
                    .findFirst()
                    .orElse("");
        }
        if (raw.isEmpty()) {
            return "";
        }
        String formatted = raw.startsWith("/") ? raw : "/" + raw + "/";
        return truncate(formatted, MAX_PHONETIC_CHARS);
    }

    private static List<DictionaryDtos.Sense> sensesOf(DictionaryDtos.Entry entry) {
        if (entry == null || entry.senses() == null) {
            return List.of();
        }
        return entry.senses();
    }

    private static boolean hasDictionaryGap(VocabEntry entry) {
        return isBlank(entry.getPos()) || isBlank(entry.getPhonetic()) || isBlank(entry.getDefinitionZh());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String firstNonBlank(String primary, String fallback) {
        if (!isBlank(primary)) {
            return primary.trim();
        }
        return fallback == null ? "" : fallback.trim();
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static String truncate(String value, int maxChars) {
        if (value == null || value.length() <= maxChars) {
            return value == null ? "" : value;
        }
        return value.substring(0, maxChars);
    }

    private record DictionaryData(String pos, String definitionZh, String phonetic) {
    }

    private record DictionaryExtras(
            String provider,
            List<String> examTypes,
            List<DictionaryDtos.WordForm> wordForms,
            List<DictionaryDtos.Phrase> phrases,
            List<DictionaryDtos.Synonym> synonyms
    ) {

        static DictionaryExtras of(DictionaryDtos.Entry entry) {
            if (entry == null) {
                return new DictionaryExtras("", List.of(), List.of(), List.of(), List.of());
            }
            return new DictionaryExtras(
                    entry.provider() == null ? "" : entry.provider(),
                    entry.examTypes() == null ? List.of() : entry.examTypes(),
                    entry.wordForms() == null ? List.of() : entry.wordForms(),
                    entry.phrases() == null ? List.of() : entry.phrases(),
                    entry.synonyms() == null ? List.of() : entry.synonyms());
        }
    }

    private VocabularyDtos.VocabCard toCard(UserVocab item, VocabEntry entry) {
        return new VocabularyDtos.VocabCard(
                item.getId(),
                entry.getId(),
                entry.getLemma(),
                entry.getPos(),
                entry.getPhonetic(),
                entry.getDefinitionEn(),
                entry.getDefinitionZh(),
                entry.getExampleEn(),
                entry.getExampleZh(),
                item.getContextSentence(),
                item.getStatus().name(),
                item.getIntervalDays(),
                item.getNextReviewAt() == null ? null : item.getNextReviewAt().toString()
        );
    }
}
