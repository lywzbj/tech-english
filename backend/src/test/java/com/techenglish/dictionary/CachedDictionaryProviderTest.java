package com.techenglish.dictionary;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 词典缓存路由契约：先查全局 dictionary_word 表；命中不访问在线/离线；
 * 未命中走词典提供方并立即返回，落库任务异步排队，且保留来源与词典类型。
 */
class CachedDictionaryProviderTest {

    private final FallbackDictionaryProvider fallback = mock(FallbackDictionaryProvider.class);
    private final DictionaryWordRepository repository = mock(DictionaryWordRepository.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<Runnable> queued = new ArrayList<>();
    private DictionaryWordStore store;
    private CachedDictionaryProvider provider;

    @BeforeEach
    void setUp() {
        store = new DictionaryWordStore(repository, objectMapper, queued::add);
        provider = new CachedDictionaryProvider(fallback, store);
    }

    @Test
    void cacheMissQueriesFallbackReturnsImmediatelyAndPersistsAsync() {
        stubNoCachedWord("hello");
        DictionaryDtos.Entry onlineEntry = entry("hello", "en2ch",
                YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
        when(fallback.findByWord("  HELLO ")).thenReturn(Optional.of(onlineEntry));

        DictionaryDtos.Entry result = provider.findByWord("  HELLO ").orElseThrow();

        assertThat(result.word()).isEqualTo("hello");
        assertThat(queued).hasSize(1);
        verify(repository, never()).saveAndFlush(any(DictionaryWord.class));

        // 执行排队的异步入库任务。
        queued.remove(0).run();

        ArgumentCaptor<DictionaryWord> saved = ArgumentCaptor.forClass(DictionaryWord.class);
        verify(repository).saveAndFlush(saved.capture());
        DictionaryWord row = saved.getValue();
        assertThat(row.getEntryId()).isEqualTo(onlineEntry.id());
        assertThat(row.getWord()).isEqualTo("hello");
        assertThat(row.getWordLower()).isEqualTo("hello");
        assertThat(row.getDictionaryType()).isEqualTo(DictionaryType.EN_ZH);
        assertThat(row.getDefinitionSource())
                .isEqualTo(YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
        assertThat(row.getLanguage()).isEqualTo("en");
        assertThat(row.getDirection()).isEqualTo("en2ch");
        assertThat(row.getPhoneticUk()).isEqualTo("həˈləʊ");
        assertThat(row.getPhoneticUs()).isEqualTo("həˈloʊ");
        assertThat(row.getSensesJson()).contains("int. 喂，你好");
        assertThat(row.getPhoneticsJson()).contains("həˈləʊ", "həˈloʊ");
        assertThat(row.getExamTypesJson()).contains("CET4");
        assertThat(row.getWordFormsJson()).contains("hellos");
        assertThat(row.getPhrasesJson()).contains("say hello");
        assertThat(row.getSynonymsJson()).contains("hi");
    }

    @Test
    void cacheHitReturnsStoredEntryWithoutCallingFallback() {
        DictionaryWord row = cachedRow();
        when(repository.findFirstByWordLowerAndDictionaryTypeAndDeletedOrderByIdDesc(
                "hello", DictionaryType.EN_ZH, 0)).thenReturn(Optional.of(row));

        DictionaryDtos.Entry result = provider.findByWord("  HELLO ").orElseThrow();

        assertThat(result.id()).isEqualTo(42L);
        assertThat(result.word()).isEqualTo("hello");
        assertThat(result.provider()).isEqualTo(YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
        assertThat(result.senses()).extracting(DictionaryDtos.Sense::text)
                .containsExactly("int. 喂，你好");
        assertThat(result.examTypes()).containsExactly("CET4");
        assertThat(result.wordForms()).extracting(DictionaryDtos.WordForm::value)
                .containsExactly("hellos");
        assertThat(result.phrases()).extracting(DictionaryDtos.Phrase::phrase)
                .containsExactly("say hello");
        assertThat(result.synonyms()).extracting(DictionaryDtos.Synonym::pos)
                .containsExactly("int.");
        assertThat(queued).isEmpty();
        verify(fallback, never()).findByWord(anyString());
    }

    @Test
    void englishEnglishEntryPersistsWithEnEnType() {
        stubNoCachedWord("serendipity");
        DictionaryDtos.Entry eeEntry = new DictionaryDtos.Entry(
                YoudaoOnlineDictionaryProvider.syntheticId("serendipity"),
                "serendipity", "en", "en2en", ",serən'dipəti", "", List.of(",serən'dipəti"),
                List.of(new DictionaryDtos.Sense(0,
                        "n. good luck in making unexpected and fortunate discoveries")),
                YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
        when(fallback.findByWord("serendipity")).thenReturn(Optional.of(eeEntry));

        provider.findByWord("serendipity");

        assertThat(queued).hasSize(1);
        queued.remove(0).run();
        ArgumentCaptor<DictionaryWord> saved = ArgumentCaptor.forClass(DictionaryWord.class);
        verify(repository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getDictionaryType()).isEqualTo(DictionaryType.EN_EN);
        assertThat(saved.getValue().getDirection()).isEqualTo("en2en");
        assertThat(saved.getValue().getDefinitionSource())
                .isEqualTo(YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
    }

    @Test
    void offlineFallbackPersistsOfflineSourceAndEnZhType() {
        stubNoCachedWord("apple");
        DictionaryDtos.Entry offlineEntry = entry("apple", "en2ch",
                YoudaoOfflineDictionaryProvider.PROVIDER_NAME);
        when(fallback.findByWord("apple")).thenReturn(Optional.of(offlineEntry));

        provider.findByWord("apple");

        queued.remove(0).run();
        ArgumentCaptor<DictionaryWord> saved = ArgumentCaptor.forClass(DictionaryWord.class);
        verify(repository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getDefinitionSource())
                .isEqualTo(YoudaoOfflineDictionaryProvider.PROVIDER_NAME);
        assertThat(saved.getValue().getDictionaryType()).isEqualTo(DictionaryType.EN_ZH);
    }

    @Test
    void cacheQueryFailureFallsBackToDictionaryProvider() {
        when(repository.findFirstByWordLowerAndDictionaryTypeAndDeletedOrderByIdDesc(
                eq("hello"), eq(DictionaryType.EN_ZH), anyInt()))
                .thenThrow(new IllegalStateException("db unavailable"));
        DictionaryDtos.Entry onlineEntry = entry("hello", "en2ch",
                YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
        when(fallback.findByWord("hello")).thenReturn(Optional.of(onlineEntry));

        DictionaryDtos.Entry result = provider.findByWord("hello").orElseThrow();

        assertThat(result.word()).isEqualTo("hello");
        verify(fallback).findByWord("hello");
    }

    @Test
    void findByIdUsesCacheFirstAndFallsBackWhenMissing() {
        DictionaryDtos.Entry onlineEntry = entry("hello", "en2ch",
                YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
        when(repository.findFirstByEntryIdAndDeletedOrderByIdDesc(onlineEntry.id(), 0))
                .thenReturn(Optional.empty());
        when(fallback.findById(onlineEntry.id())).thenReturn(Optional.of(onlineEntry));

        DictionaryDtos.Entry result = provider.findById(onlineEntry.id()).orElseThrow();

        assertThat(result.word()).isEqualTo("hello");
        assertThat(queued).hasSize(1);
        verify(repository).findFirstByEntryIdAndDeletedOrderByIdDesc(onlineEntry.id(), 0);
    }

    private void stubNoCachedWord(String wordLower) {
        when(repository.findFirstByWordLowerAndDictionaryTypeAndDeletedOrderByIdDesc(
                wordLower, DictionaryType.EN_ZH, 0)).thenReturn(Optional.empty());
        when(repository.findFirstByWordLowerAndDictionaryTypeAndDeletedOrderByIdDesc(
                wordLower, DictionaryType.EN_EN, 0)).thenReturn(Optional.empty());
    }

    private static DictionaryDtos.Entry entry(String word, String direction, String source) {
        return new DictionaryDtos.Entry(
                YoudaoOnlineDictionaryProvider.syntheticId(word),
                word,
                "en",
                direction,
                "həˈləʊ",
                "həˈloʊ",
                List.of("həˈləʊ", "həˈloʊ"),
                List.of(new DictionaryDtos.Sense(0, "int. 喂，你好")),
                source,
                List.of("CET4"),
                List.of(new DictionaryDtos.WordForm("复数", "hellos")),
                List.of(new DictionaryDtos.Phrase("say hello", List.of("打招呼"))),
                List.of(new DictionaryDtos.Synonym("int.", "你好", List.of("hi"))));
    }

    private DictionaryWord cachedRow() {
        DictionaryWord row = new DictionaryWord();
        row.setEntryId(42L);
        row.setWord("hello");
        row.setWordLower("hello");
        row.setDictionaryType(DictionaryType.EN_ZH);
        row.setDefinitionSource(YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
        row.setLanguage("en");
        row.setDirection("en2ch");
        row.setPhoneticUk("həˈləʊ");
        row.setPhoneticUs("həˈloʊ");
        row.setPhoneticsJson("[\"həˈləʊ\",\"həˈloʊ\"]");
        row.setSensesJson("[{\"index\":0,\"text\":\"int. 喂，你好\"}]");
        row.setExamTypesJson("[\"CET4\"]");
        row.setWordFormsJson("[{\"name\":\"复数\",\"value\":\"hellos\"}]");
        row.setPhrasesJson("[{\"phrase\":\"say hello\",\"translations\":[\"打招呼\"]}]");
        row.setSynonymsJson("[{\"pos\":\"int.\",\"translation\":\"你好\",\"words\":[\"hi\"]}]");
        return row;
    }
}
