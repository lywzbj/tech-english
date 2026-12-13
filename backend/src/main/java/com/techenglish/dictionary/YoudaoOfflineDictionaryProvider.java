package com.techenglish.dictionary;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 有道离线词库实现。词库由 {@code scripts/build-youdao-db.py} 生成，和业务主库
 * 是两个独立的 SQLite 文件。
 *
 * <p>这里刻意不接入 Spring 的多数据源/JPA：那会额外创建 EntityManagerFactory、
 * 事务管理器和 Hibernate 会话，只为几条只读查询并不划算。实际开销只是一个
 * 小 Hikari 只读连接池（默认 4 条连接）和一个 JdbcTemplate，启动成本可忽略。</p>
 */
@Component
public class YoudaoOfflineDictionaryProvider implements DictionaryProvider, AutoCloseable {

    public static final String PROVIDER_NAME = "youdao-offline";

    private static final Logger log = LoggerFactory.getLogger(YoudaoOfflineDictionaryProvider.class);
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\u00a0\\u200b]+");
    private static final TypeReference<List<String>> PHONETIC_LIST = new TypeReference<>() {
    };
    private static final int MAX_QUERY_CHARS = 120;

    private final DictionaryProperties properties;
    private final ObjectMapper objectMapper;
    private final HikariDataSource dataSource;
    private final JdbcTemplate jdbc;
    private final boolean available;

    public YoudaoOfflineDictionaryProvider(DictionaryProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        Path path = Path.of(properties.getPath()).toAbsolutePath().normalize();

        HikariDataSource pool = null;
        JdbcTemplate template = null;
        boolean ready = false;
        if (!properties.isEnabled()) {
            log.info("离线词库已关闭（app.dictionary.enabled=false）。");
        } else if (!Files.isRegularFile(path)) {
            log.warn("离线词库不存在：{}。可运行 python3 -I scripts/build-youdao-db.py 生成。", path);
        } else {
            try {
                HikariConfig config = new HikariConfig();
                config.setPoolName("youdao-dictionary");
                config.setDriverClassName("org.sqlite.JDBC");
                config.setJdbcUrl("jdbc:sqlite:" + path);
                config.setMaximumPoolSize(Math.max(1, properties.getPoolSize()));
                config.setMinimumIdle(1);
                config.setConnectionTimeout(5_000);
                // 词典运行期只读；即使代码出错也不会写坏构建产物。
                config.setConnectionInitSql("PRAGMA query_only=ON");
                config.addDataSourceProperty("busy_timeout", "3000");
                pool = new HikariDataSource(config);
                template = new JdbcTemplate(pool);

                Integer count = template.queryForObject("SELECT COUNT(*) FROM words", Integer.class);
                ready = true;
                log.info("离线词库已就绪：{}（{} 词条，连接池 {}）。",
                        path, count, config.getMaximumPoolSize());
            } catch (RuntimeException ex) {
                log.warn("离线词库无法使用：{}（{}）。", path, ex.getMessage());
                if (pool != null) {
                    pool.close();
                }
                pool = null;
                template = null;
            }
        }

        this.dataSource = pool;
        this.jdbc = template;
        this.available = ready;
    }

    @Override
    public String name() {
        return PROVIDER_NAME;
    }

    @Override
    public boolean isAvailable() {
        return available;
    }

    @Override
    public List<DictionaryDtos.Suggestion> suggest(String query, int limit) {
        String normalized = normalize(query);
        if (normalized.isEmpty()) {
            return List.of();
        }
        requireAvailable();
        int safeLimit = limit <= 0
                ? properties.getSuggestDefaultLimit()
                : Math.min(limit, properties.getSuggestMaxLimit());
        safeLimit = Math.max(1, safeLimit);

        // 前缀区间比 LIKE 更稳定地吃到 word_lower 索引，也不需要转义 %/_。
        String upperBound = prefixUpperBound(normalized);
        try {
            return jdbc.query("""
                            SELECT w.id, w.word, w.phonetic_uk, w.phonetic_us,
                                   COALESCE((SELECT s.text FROM senses s
                                             WHERE s.word_id = w.id
                                             ORDER BY s.sense_index LIMIT 1),
                                            w.definition) AS brief
                            FROM words w
                            WHERE w.word_lower >= ? AND w.word_lower < ?
                              AND w.id = (SELECT MIN(w2.id) FROM words w2
                                          WHERE w2.word_lower = w.word_lower)
                            ORDER BY CASE WHEN w.word_lower = ? THEN 0 ELSE 1 END,
                                     -- 有音标的通常是常用词，排在无音标的缩写前面
                                     CASE WHEN w.phonetic_count > 0 THEN 0 ELSE 1 END,
                                     -- 小写词头优先于全大写缩写（如 apple 先于 APPL）
                                     CASE WHEN w.word = w.word_lower THEN 0 ELSE 1 END,
                                     length(w.word_lower), w.word_lower, w.id
                            LIMIT ?
                            """,
                    (rs, rowNum) -> new DictionaryDtos.Suggestion(
                            rs.getLong("id"),
                            rs.getString("word"),
                            rs.getString("phonetic_uk"),
                            rs.getString("phonetic_us"),
                            brief(rs.getString("brief"))),
                    normalized, upperBound, normalized, safeLimit);
        } catch (DataAccessException ex) {
            throw queryFailed(ex);
        }
    }

    @Override
    public Optional<DictionaryDtos.Entry> findById(long id) {
        if (id <= 0) {
            return Optional.empty();
        }
        requireAvailable();
        return loadWord("WHERE id = ?", id);
    }

    @Override
    public Optional<DictionaryDtos.Entry> findByWord(String word) {
        String cleaned = clean(word);
        if (cleaned.isEmpty()) {
            return Optional.empty();
        }
        requireAvailable();
        String normalized = cleaned.toLowerCase(Locale.ROOT);
        // 大小写完全一致的词条优先，其次取释义最多的条目。
        return loadWord("""
                        WHERE word_lower = ?
                        ORDER BY (word = ?) DESC, sense_count DESC, id ASC
                        LIMIT 1
                        """,
                normalized, cleaned);
    }

    @Override
    public List<DictionaryDtos.WordBrief> listByPos(String pos, int limit) {
        requireAvailable();
        String wanted = pos == null ? "" : pos.strip().toLowerCase(Locale.ROOT);
        if (wanted.isEmpty() || limit <= 0) {
            return List.of();
        }
        try {
            // pos 列存的是逗号分隔集合（"adj,n"）：精确匹配或位于集合中。
            return jdbc.query("""
                            SELECT id, word, pos, definition, sense_count
                            FROM words
                            WHERE pos = ? OR pos LIKE ? || ',%' OR pos LIKE '%,' || ?
                               OR pos LIKE '%,' || ? || ',%'
                            ORDER BY sense_count DESC, id
                            LIMIT ?
                            """,
                    (rs, rowNum) -> new DictionaryDtos.WordBrief(
                            rs.getLong("id"),
                            rs.getString("word"),
                            rs.getString("pos"),
                            rs.getString("definition"),
                            rs.getInt("sense_count")),
                    wanted, wanted, wanted, wanted, limit);
        } catch (DataAccessException ex) {
            throw queryFailed(ex);
        }
    }

    @Override
    public void close() {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    private Optional<DictionaryDtos.Entry> loadWord(String whereClause, Object... args) {
        try {
            List<WordRow> rows = jdbc.query("""
                            SELECT id, word, language, direction, phonetic_uk,
                                   phonetic_us, phonetics_json, definition
                            FROM words
                            """ + whereClause,
                    (rs, rowNum) -> new WordRow(
                            rs.getLong("id"),
                            rs.getString("word"),
                            rs.getString("language"),
                            rs.getString("direction"),
                            rs.getString("phonetic_uk"),
                            rs.getString("phonetic_us"),
                            rs.getString("phonetics_json")),
                    args);
            if (rows.isEmpty()) {
                return Optional.empty();
            }
            WordRow row = rows.get(0);
            List<DictionaryDtos.Sense> senses = jdbc.query("""
                            SELECT sense_index, text
                            FROM senses
                            WHERE word_id = ?
                            ORDER BY sense_index
                            """,
                    (rs, rowNum) -> new DictionaryDtos.Sense(
                            rs.getInt("sense_index"),
                            rs.getString("text")),
                    row.id());
            return Optional.of(new DictionaryDtos.Entry(
                    row.id(),
                    row.word(),
                    row.language(),
                    row.direction(),
                    row.phoneticUk(),
                    row.phoneticUs(),
                    readPhonetics(row.phoneticsJson(), row.phoneticUk(), row.phoneticUs()),
                    senses,
                    PROVIDER_NAME));
        } catch (DataAccessException ex) {
            throw queryFailed(ex);
        }
    }

    private List<String> readPhonetics(String json, String uk, String us) {
        try {
            List<String> parsed = objectMapper.readValue(json, PHONETIC_LIST);
            List<String> cleaned = parsed.stream()
                    .filter(Objects::nonNull)
                    .map(String::strip)
                    .filter(value -> !value.isEmpty())
                    .toList();
            if (!cleaned.isEmpty()) {
                return cleaned;
            }
        } catch (Exception ignored) {
            // 旧版本或手工数据可能没有合法 JSON，回退到两个固定列即可。
        }
        List<String> fallback = new ArrayList<>(2);
        if (uk != null && !uk.isBlank()) {
            fallback.add(uk.strip());
        }
        if (us != null && !us.isBlank() && !us.equals(uk)) {
            fallback.add(us.strip());
        }
        return fallback;
    }

    private String brief(String value) {
        if (value == null) {
            return "";
        }
        String text = value.strip();
        if (text.isEmpty()) {
            return "";
        }
        int max = Math.max(8, properties.getBriefLength());
        if (text.codePointCount(0, text.length()) <= max) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, max)) + "…";
    }

    /** 统一空白、去掉首尾空格并限制长度；用于联想查询。 */
    private static String normalize(String value) {
        return clean(value).toLowerCase(Locale.ROOT);
    }

    /** 与构建脚本一致的词头清洗：NBSP、零宽空格和普通空白都折叠为一个空格。 */
    private static String clean(String value) {
        if (value == null) {
            return "";
        }
        String cleaned = WHITESPACE.matcher(value).replaceAll(" ").trim();
        int codePoints = cleaned.codePointCount(0, cleaned.length());
        if (codePoints > MAX_QUERY_CHARS) {
            cleaned = cleaned.substring(0, cleaned.offsetByCodePoints(0, MAX_QUERY_CHARS));
        }
        return cleaned;
    }

    /** 前缀区间的右端点：最后一个码点 + 1，保证覆盖所有以该前缀开头的词。 */
    private static String prefixUpperBound(String prefix) {
        int last = prefix.codePointBefore(prefix.length());
        if (last >= Character.MAX_CODE_POINT) {
            return prefix + '\uffff';
        }
        return prefix.substring(0, prefix.length() - Character.charCount(last))
                + new String(Character.toChars(last + 1));
    }

    private void requireAvailable() {
        if (!available) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DICTIONARY_UNAVAILABLE",
                    "离线词库不可用，请先运行 scripts/build-youdao-db.py 生成 backend/data/youdao.db");
        }
    }

    private ApiException queryFailed(DataAccessException ex) {
        log.error("离线词库查询失败", ex);
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DICTIONARY_UNAVAILABLE",
                "离线词库查询失败，请稍后重试");
    }

    private record WordRow(
            long id,
            String word,
            String language,
            String direction,
            String phoneticUk,
            String phoneticUs,
            String phoneticsJson
    ) {
    }
}
