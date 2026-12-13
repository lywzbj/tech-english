package com.techenglish.dictionary;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * 离线词典实现的契约：前缀联想去重、完全匹配优先、音标/释义读取，
 * 以及词库缺失时返回 503 而不是让应用启动失败。
 */
class YoudaoOfflineDictionaryProviderTest {

    @TempDir
    Path tempDir;

    private DictionaryProperties properties;
    private YoudaoOfflineDictionaryProvider provider;

    @BeforeEach
    void setUp() throws Exception {
        Path db = tempDir.resolve("youdao.db");
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + db)) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("""
                        CREATE TABLE words (
                            id             INTEGER PRIMARY KEY,
                            word           TEXT NOT NULL,
                            word_lower     TEXT NOT NULL,
                            direction      TEXT NOT NULL,
                            language       TEXT NOT NULL,
                            phonetic_uk    TEXT NOT NULL DEFAULT '',
                            phonetic_us    TEXT NOT NULL DEFAULT '',
                            phonetics_json TEXT NOT NULL DEFAULT '[]',
                            definition     TEXT NOT NULL DEFAULT '',
                            phonetic_count INTEGER NOT NULL DEFAULT 0,
                            sense_count    INTEGER NOT NULL DEFAULT 0,
                            source_file    TEXT NOT NULL
                        )
                        """);
                statement.execute("""
                        CREATE TABLE senses (
                            word_id     INTEGER NOT NULL,
                            sense_index INTEGER NOT NULL,
                            text        TEXT NOT NULL,
                            PRIMARY KEY (word_id, sense_index)
                        ) WITHOUT ROWID
                        """);
                statement.execute("CREATE INDEX idx_words_word_lower ON words(word_lower)");
            }

            insertWord(connection, 1, "apple", "apple", "en2ch",
                    "'æp(ə)l", "'æpl", "[\"'æp(ə)l\",\"'æpl\"]", "n. 苹果", 2);
            insertSense(connection, 1, 0, "n. 苹果");
            insertSense(connection, 1, 1, "n. 苹果树");

            insertWord(connection, 2, "application", "application", "en2ch",
                    "", "", "[]", "n. 应用；应用程序", 1);
            insertSense(connection, 2, 0, "n. 应用；应用程序");

            // 同一词头的大小写变体：联想结果只能出现一次。
            insertWord(connection, 3, "APPLE", "apple", "en2ch",
                    "", "", "[]", "n. 苹果（大写）", 1);
            insertSense(connection, 3, 0, "n. 苹果（大写）");

            insertWord(connection, 4, "apply", "apply", "en2ch",
                    "ə'plaɪ", "ə'plaɪ", "[\"ə'plaɪ\"]", "vt. 申请；应用", 1);
            insertSense(connection, 4, 0, "vt. 申请；应用");

            insertWord(connection, 5, "应用", "应用", "ch2en",
                    "", "", "[]", "n. 应用", 1);
            insertSense(connection, 5, 0, "n. 应用");

            insertWord(connection, 6, "app", "app", "en2ch",
                    "", "", "[]", "n. 应用程序", 1);
            insertSense(connection, 6, 0, "n. 应用程序");
        }

        properties = new DictionaryProperties();
        properties.setPath(db.toString());
        properties.setPoolSize(1);
        provider = new YoudaoOfflineDictionaryProvider(properties, new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        if (provider != null) {
            provider.close();
        }
    }

    @Test
    void suggestReturnsPrefixMatchesDeDupedWithExactFirst() {
        List<DictionaryDtos.Suggestion> suggestions = provider.suggest("app", 10);

        assertThat(suggestions).extracting(DictionaryDtos.Suggestion::word)
                .containsExactly("app", "apple", "apply", "application");
        assertThat(suggestions.get(0).brief()).isEqualTo("n. 应用程序");
        assertThat(suggestions.get(1).brief()).isEqualTo("n. 苹果");
        assertThat(suggestions.get(1).phoneticUk()).isEqualTo("'æp(ə)l");
    }

    @Test
    void suggestNormalizesCaseAndWhitespace() {
        List<DictionaryDtos.Suggestion> suggestions = provider.suggest("  APPLE  ", 10);

        assertThat(suggestions).extracting(DictionaryDtos.Suggestion::word)
                .containsExactly("apple");
    }

    @Test
    void suggestClampsLimitAndMatchesChineseHeadwords() {
        assertThat(provider.suggest("app", 1)).hasSize(1);
        assertThat(provider.suggest("app", 0)).hasSize(4);
        assertThat(provider.suggest("应用", 10))
                .extracting(DictionaryDtos.Suggestion::word)
                .containsExactly("应用");
        assertThat(provider.suggest("   ", 10)).isEmpty();
    }

    @Test
    void findByIdReturnsPhoneticsAndSenses() {
        DictionaryDtos.Entry entry = provider.findById(1).orElseThrow();

        assertThat(entry.word()).isEqualTo("apple");
        assertThat(entry.direction()).isEqualTo("en2ch");
        assertThat(entry.language()).isEqualTo("en");
        assertThat(entry.provider()).isEqualTo(YoudaoOfflineDictionaryProvider.PROVIDER_NAME);
        assertThat(entry.phonetics()).containsExactly("'æp(ə)l", "'æpl");
        assertThat(entry.senses()).extracting(DictionaryDtos.Sense::text)
                .containsExactly("n. 苹果", "n. 苹果树");
    }

    @Test
    void findByWordPrefersExactCaseThenFallsBackToMostSenses() {
        assertThat(provider.findByWord("APPLE").orElseThrow().id()).isEqualTo(3);
        assertThat(provider.findByWord("apple").orElseThrow().id()).isEqualTo(1);
        assertThat(provider.findByWord("  Apple ").orElseThrow().id()).isEqualTo(1);
        assertThat(provider.findByWord("missing")).isEmpty();
        assertThat(provider.findByWord("  ")).isEmpty();
    }

    @Test
    void missingDictionaryMakesProviderUnavailableInsteadOfFailingStartup() {
        DictionaryProperties missing = new DictionaryProperties();
        missing.setPath(tempDir.resolve("not-built.db").toString());

        try (YoudaoOfflineDictionaryProvider unavailable =
                     new YoudaoOfflineDictionaryProvider(missing, new ObjectMapper())) {
            assertThat(unavailable.isAvailable()).isFalse();
            ApiException error = catchThrowableOfType(
                    () -> unavailable.suggest("apple", 10), ApiException.class);
            assertThat(error.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(error.getCode()).isEqualTo("DICTIONARY_UNAVAILABLE");
        }
    }

    private static void insertWord(Connection connection, long id, String word, String wordLower,
                                   String direction, String phoneticUk, String phoneticUs,
                                   String phoneticsJson, String definition, int senseCount)
            throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO words (id, word, word_lower, direction, language, phonetic_uk,
                                   phonetic_us, phonetics_json, definition, phonetic_count,
                                   sense_count, source_file)
                VALUES (?, ?, ?, ?, 'en', ?, ?, ?, ?, ?, ?, 'dicten.db')
                """)) {
            statement.setLong(1, id);
            statement.setString(2, word);
            statement.setString(3, wordLower);
            statement.setString(4, direction);
            statement.setString(5, phoneticUk);
            statement.setString(6, phoneticUs);
            statement.setString(7, phoneticsJson);
            statement.setString(8, definition);
            statement.setInt(9, phoneticsJson.equals("[]") ? 0 : 1);
            statement.setInt(10, senseCount);
            statement.executeUpdate();
        }
    }

    private static void insertSense(Connection connection, long wordId, int index, String text)
            throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO senses (word_id, sense_index, text) VALUES (?, ?, ?)")) {
            statement.setLong(1, wordId);
            statement.setInt(2, index);
            statement.setString(3, text);
            statement.executeUpdate();
        }
    }
}
