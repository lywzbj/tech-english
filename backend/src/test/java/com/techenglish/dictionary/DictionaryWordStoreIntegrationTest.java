package com.techenglish.dictionary;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证 dictionary_word 表迁移、JPA 映射以及异步落库后的缓存回读。
 */
@SpringBootTest
@ActiveProfiles("test")
class DictionaryWordStoreIntegrationTest {

    @Autowired
    private DictionaryWordStore store;

    @Autowired
    private DictionaryWordRepository repository;

    @Test
    void savesAsynchronouslyAndReadsBackThroughCache() throws Exception {
        String word = "cacheintegration";
        DictionaryDtos.Entry entry = new DictionaryDtos.Entry(
                YoudaoOnlineDictionaryProvider.syntheticId(word),
                word,
                "en",
                "en2ch",
                "ˈkæʃ",
                "ˈkæʃ",
                List.of("ˈkæʃ"),
                List.of(new DictionaryDtos.Sense(0, "n. 缓存")),
                YoudaoOnlineDictionaryProvider.PROVIDER_NAME,
                List.of("CET4"),
                List.of(new DictionaryDtos.WordForm("复数", "cacheintegrations")),
                List.of(new DictionaryDtos.Phrase("cache integration", List.of("缓存集成"))),
                List.of(new DictionaryDtos.Synonym("n.", "缓存", List.of("buffer"))));

        store.saveAsync(entry);

        DictionaryWord row = awaitRow(word);
        assertThat(row.getEntryId()).isEqualTo(entry.id());
        assertThat(row.getDictionaryType()).isEqualTo(DictionaryType.EN_ZH);
        assertThat(row.getDefinitionSource()).isEqualTo(YoudaoOnlineDictionaryProvider.PROVIDER_NAME);

        DictionaryDtos.Entry cached = store.findByWord("  CACHEINTEGRATION ").orElseThrow();
        assertThat(cached.id()).isEqualTo(entry.id());
        assertThat(cached.word()).isEqualTo(word);
        assertThat(cached.provider()).isEqualTo(YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
        assertThat(cached.senses()).extracting(DictionaryDtos.Sense::text)
                .containsExactly("n. 缓存");
        assertThat(cached.examTypes()).containsExactly("CET4");
        assertThat(cached.wordForms()).extracting(DictionaryDtos.WordForm::value)
                .containsExactly("cacheintegrations");
        assertThat(cached.phrases()).extracting(DictionaryDtos.Phrase::phrase)
                .containsExactly("cache integration");
        assertThat(cached.synonyms()).extracting(DictionaryDtos.Synonym::pos)
                .containsExactly("n.");
    }

    private DictionaryWord awaitRow(String word) throws Exception {
        long deadline = System.currentTimeMillis() + 5_000;
        Optional<DictionaryWord> row = Optional.empty();
        while (System.currentTimeMillis() < deadline) {
            row = repository.findFirstByWordLowerAndDictionaryTypeAndDeletedOrderByIdDesc(
                    word, DictionaryType.EN_ZH, 0);
            if (row.isPresent()) {
                return row.get();
            }
            Thread.sleep(25);
        }
        assertThat(row).isPresent();
        return row.orElseThrow();
    }
}
