package com.techenglish.dictionary;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;

/**
 * 全局英文单词缓存表的读写封装。
 *
 * <p>查询时同步查表，命中直接返回；未命中由上层走词典提供方，再调用
 * {@link #saveAsync(DictionaryDtos.Entry)} 异步写入。缓存表读写失败只记录日志并
 * 降级，不阻塞查词主流程。</p>
 */
@Component
public class DictionaryWordStore {

    private static final Logger log = LoggerFactory.getLogger(DictionaryWordStore.class);
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\u00a0\\u200b]+");
    private static final int MAX_WORD_CHARS = 120;
    private static final int MAX_TEXT_COLUMN_CHARS = 80;
    private static final String UNKNOWN_SOURCE = "unknown";

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };
    private static final TypeReference<List<DictionaryDtos.Sense>> SENSE_LIST = new TypeReference<>() {
    };
    private static final TypeReference<List<DictionaryDtos.WordForm>> WORD_FORM_LIST = new TypeReference<>() {
    };
    private static final TypeReference<List<DictionaryDtos.Phrase>> PHRASE_LIST = new TypeReference<>() {
    };
    private static final TypeReference<List<DictionaryDtos.Synonym>> SYNONYM_LIST = new TypeReference<>() {
    };

    private final DictionaryWordRepository repository;
    private final ObjectMapper objectMapper;
    private final Executor asyncExecutor;

    public DictionaryWordStore(DictionaryWordRepository repository,
                               ObjectMapper objectMapper,
                               @Qualifier("dictionaryCacheExecutor") Executor asyncExecutor) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.asyncExecutor = asyncExecutor;
    }

    /** 按词头查缓存：优先英中词典，其次英英词典。 */
    public Optional<DictionaryDtos.Entry> findByWord(String word) {
        String cleaned = clean(word);
        if (cleaned.isEmpty()) {
            return Optional.empty();
        }
        String wordLower = cleaned.toLowerCase(Locale.ROOT);
        try {
            Optional<DictionaryWord> row = repository
                    .findFirstByWordLowerAndDictionaryTypeAndDeletedOrderByIdDesc(
                            wordLower, DictionaryType.EN_ZH, 0)
                    .or(() -> repository
                            .findFirstByWordLowerAndDictionaryTypeAndDeletedOrderByIdDesc(
                                    wordLower, DictionaryType.EN_EN, 0));
            return row.map(this::toEntry);
        } catch (RuntimeException ex) {
            log.warn("词典缓存查询失败（{}），降级到在线/离线词典：{}", cleaned, ex.getMessage());
            return Optional.empty();
        }
    }

    /** 兼容按词典原始 id 查询的旧路由。 */
    public Optional<DictionaryDtos.Entry> findById(long entryId) {
        if (entryId == 0) {
            return Optional.empty();
        }
        try {
            return repository.findFirstByEntryIdAndDeletedOrderByIdDesc(entryId, 0)
                    .map(this::toEntry);
        } catch (RuntimeException ex) {
            log.warn("词典缓存按 id 查询失败（{}），降级到在线/离线词典：{}", entryId, ex.getMessage());
            return Optional.empty();
        }
    }

    /**
     * 异步落库：只提交任务后立即返回，不等待写库结果。
     * 同一词头 + 词典类型已存在时保持首次写入的数据；并发重复写入忽略唯一键冲突。
     */
    public void saveAsync(DictionaryDtos.Entry entry) {
        if (entry == null || clean(entry.word()).isEmpty()) {
            return;
        }
        try {
            asyncExecutor.execute(() -> persist(entry));
        } catch (RuntimeException ex) {
            log.warn("词典缓存异步任务提交失败（{}）：{}", entry.word(), ex.getMessage());
        }
    }

    private void persist(DictionaryDtos.Entry entry) {
        String word = clean(entry.word());
        if (word.isEmpty()) {
            return;
        }
        String wordLower = word.toLowerCase(Locale.ROOT);
        DictionaryType type = DictionaryType.fromDirection(entry.direction());
        try {
            boolean exists = repository
                    .findFirstByWordLowerAndDictionaryTypeAndDeletedOrderByIdDesc(wordLower, type, 0)
                    .isPresent();
            if (exists) {
                return;
            }
            repository.saveAndFlush(toEntity(entry, word, wordLower, type));
        } catch (DataIntegrityViolationException ex) {
            // 并发查同一个词时可能同时写入，唯一索引兜底即可。
            log.debug("词典缓存已由并发请求写入（{} / {}）。", wordLower, type);
        } catch (RuntimeException ex) {
            log.warn("词典缓存异步落库失败（{} / {}）：{}", wordLower, type, ex.getMessage());
        }
    }

    private DictionaryWord toEntity(DictionaryDtos.Entry entry, String word,
                                    String wordLower, DictionaryType type) {
        DictionaryWord row = new DictionaryWord();
        row.setEntryId(entry.id());
        row.setWord(truncate(word, MAX_WORD_CHARS));
        row.setWordLower(truncate(wordLower, MAX_WORD_CHARS));
        row.setDictionaryType(type);
        String source = entry.provider() == null ? "" : entry.provider().trim();
        row.setDefinitionSource(truncate(source.isEmpty() ? UNKNOWN_SOURCE : source, 40));
        row.setLanguage(truncate(entry.language(), 20));
        row.setDirection(truncate(entry.direction(), 20));
        row.setPhoneticUk(truncate(entry.phoneticUk(), MAX_TEXT_COLUMN_CHARS));
        row.setPhoneticUs(truncate(entry.phoneticUs(), MAX_TEXT_COLUMN_CHARS));
        row.setPhoneticsJson(writeJson(entry.phonetics()));
        row.setSensesJson(writeJson(entry.senses()));
        row.setExamTypesJson(writeJson(entry.examTypes()));
        row.setWordFormsJson(writeJson(entry.wordForms()));
        row.setPhrasesJson(writeJson(entry.phrases()));
        row.setSynonymsJson(writeJson(entry.synonyms()));
        return row;
    }

    private DictionaryDtos.Entry toEntry(DictionaryWord row) {
        return new DictionaryDtos.Entry(
                row.getEntryId() == null ? 0L : row.getEntryId(),
                row.getWord(),
                row.getLanguage(),
                row.getDirection(),
                row.getPhoneticUk(),
                row.getPhoneticUs(),
                readList(row.getPhoneticsJson(), STRING_LIST),
                readList(row.getSensesJson(), SENSE_LIST),
                row.getDefinitionSource() == null ? "" : row.getDefinitionSource(),
                readList(row.getExamTypesJson(), STRING_LIST),
                readList(row.getWordFormsJson(), WORD_FORM_LIST),
                readList(row.getPhrasesJson(), PHRASE_LIST),
                readList(row.getSynonymsJson(), SYNONYM_LIST));
    }

    private String writeJson(List<?> values) {
        List<?> safe = values == null ? List.of() : values;
        try {
            return objectMapper.writeValueAsString(safe);
        } catch (Exception ex) {
            log.warn("词典缓存序列化失败：{}", ex.getMessage());
            return "[]";
        }
    }

    private <T> List<T> readList(String json, TypeReference<List<T>> type) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<T> parsed = objectMapper.readValue(json, type);
            if (parsed == null) {
                return List.of();
            }
            return parsed.stream().filter(Objects::nonNull).toList();
        } catch (Exception ex) {
            log.warn("词典缓存 JSON 解析失败：{}", ex.getMessage());
            return List.of();
        }
    }

    /** 与在线/离线词典一致的词头清洗。 */
    private static String clean(String value) {
        if (value == null) {
            return "";
        }
        String cleaned = WHITESPACE.matcher(value).replaceAll(" ").trim();
        int codePoints = cleaned.codePointCount(0, cleaned.length());
        if (codePoints > MAX_WORD_CHARS) {
            cleaned = cleaned.substring(0, cleaned.offsetByCodePoints(0, MAX_WORD_CHARS));
        }
        return cleaned;
    }

    private static String truncate(String value, int maxChars) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() <= maxChars) {
            return trimmed;
        }
        return trimmed.substring(0, maxChars);
    }
}
