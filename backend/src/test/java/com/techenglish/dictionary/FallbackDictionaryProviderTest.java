package com.techenglish.dictionary;

import com.techenglish.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 查词路由契约：默认在线，在线失败或未收录时回退离线；离线 id 与标签
 * 在在线命中时保持不变；联想和词形题库只使用离线实现。
 */
class FallbackDictionaryProviderTest {

    private final YoudaoOnlineDictionaryProvider online = mock(YoudaoOnlineDictionaryProvider.class);
    private final YoudaoOfflineDictionaryProvider offline = mock(YoudaoOfflineDictionaryProvider.class);
    private final FallbackDictionaryProvider provider =
            new FallbackDictionaryProvider(online, offline);

    private static DictionaryDtos.Entry onlineEntry(String word) {
        return new DictionaryDtos.Entry(
                YoudaoOnlineDictionaryProvider.syntheticId(word),
                word,
                "en",
                "en2ch",
                "həˈləʊ",
                "həˈloʊ",
                List.of("həˈləʊ", "həˈloʊ"),
                List.of(new DictionaryDtos.Sense(0, "int. 喂，你好")),
                YoudaoOnlineDictionaryProvider.PROVIDER_NAME,
                List.of("CET4"),
                List.of(new DictionaryDtos.WordForm("复数", "hellos")),
                List.of(new DictionaryDtos.Phrase("say hello", List.of("打招呼"))),
                List.of(new DictionaryDtos.Synonym("int.", "你好", List.of("hi"))));
    }

    private static DictionaryDtos.Entry offlineEntry(long id, String word) {
        return new DictionaryDtos.Entry(
                id,
                word,
                "en",
                "en2ch",
                "həˈləʊ",
                "",
                List.of("həˈləʊ"),
                List.of(new DictionaryDtos.Sense(0, "int. 喂，你好")),
                YoudaoOfflineDictionaryProvider.PROVIDER_NAME);
    }

    @Test
    void onlineIsPreferredAndKeepsOfflineIdForTags() {
        when(online.isAvailable()).thenReturn(true);
        when(online.findByWord("hello")).thenReturn(Optional.of(onlineEntry("hello")));
        when(offline.isAvailable()).thenReturn(true);
        when(offline.findByWord("hello")).thenReturn(Optional.of(offlineEntry(42L, "hello")));

        DictionaryDtos.Entry entry = provider.findByWord("hello").orElseThrow();

        assertThat(entry.id()).isEqualTo(42L);
        assertThat(entry.provider()).isEqualTo(YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
        assertThat(entry.senses()).extracting(DictionaryDtos.Sense::text)
                .containsExactly("int. 喂，你好");
        assertThat(entry.examTypes()).containsExactly("CET4");
        assertThat(entry.phrases()).hasSize(1);
    }

    @Test
    void fallsBackToOfflineWhenOnlineFails() {
        when(online.isAvailable()).thenReturn(true);
        when(online.findByWord("hello")).thenThrow(new IllegalStateException("offline"));
        when(offline.isAvailable()).thenReturn(true);
        when(offline.findByWord("hello")).thenReturn(Optional.of(offlineEntry(42L, "hello")));

        DictionaryDtos.Entry entry = provider.findByWord("hello").orElseThrow();

        assertThat(entry.id()).isEqualTo(42L);
        assertThat(entry.provider()).isEqualTo(YoudaoOfflineDictionaryProvider.PROVIDER_NAME);
    }

    @Test
    void fallsBackToOfflineWhenOnlineHasNoEntry() {
        when(online.isAvailable()).thenReturn(true);
        when(online.findByWord("apple")).thenReturn(Optional.empty());
        when(offline.isAvailable()).thenReturn(true);
        when(offline.findByWord("apple")).thenReturn(Optional.of(offlineEntry(7L, "apple")));

        assertThat(provider.findByWord("apple").orElseThrow().id()).isEqualTo(7L);
    }

    @Test
    void findByIdLoadsOnlineContentForOfflineWordId() {
        when(offline.isAvailable()).thenReturn(true);
        when(offline.findById(42L)).thenReturn(Optional.of(offlineEntry(42L, "hello")));
        when(online.isAvailable()).thenReturn(true);
        when(online.findByWord("hello")).thenReturn(Optional.of(onlineEntry("hello")));

        DictionaryDtos.Entry entry = provider.findById(42L).orElseThrow();

        assertThat(entry.id()).isEqualTo(42L);
        assertThat(entry.provider()).isEqualTo(YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
        assertThat(entry.wordForms()).hasSize(1);
    }

    @Test
    void findByIdFallsBackToOfflineContentWhenOnlineFails() {
        when(offline.isAvailable()).thenReturn(true);
        when(offline.findById(42L)).thenReturn(Optional.of(offlineEntry(42L, "hello")));
        when(online.isAvailable()).thenReturn(true);
        when(online.findByWord("hello")).thenThrow(new IllegalStateException("offline"));

        DictionaryDtos.Entry entry = provider.findById(42L).orElseThrow();

        assertThat(entry.provider()).isEqualTo(YoudaoOfflineDictionaryProvider.PROVIDER_NAME);
    }

    @Test
    void syntheticOnlineIdResolvesThroughOnlineProvider() {
        DictionaryDtos.Entry onlineEntry = onlineEntry("hello");
        when(online.isAvailable()).thenReturn(true);
        when(online.findById(onlineEntry.id())).thenReturn(Optional.of(onlineEntry));

        DictionaryDtos.Entry entry = provider.findById(onlineEntry.id()).orElseThrow();

        assertThat(entry.word()).isEqualTo("hello");
    }

    @Test
    void throws503OnlyWhenNeitherProviderCanServe() {
        when(online.isAvailable()).thenReturn(false);
        when(offline.isAvailable()).thenReturn(false);

        ApiException error = catchThrowableOfType(
                () -> provider.findByWord("hello"), ApiException.class);
        assertThat(error.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(error.getCode()).isEqualTo("DICTIONARY_UNAVAILABLE");
        assertThat(provider.suggest("he", 5)).isEmpty();
        assertThat(provider.listByPos("n", 5)).isEmpty();
        verify(online, never()).findByWord(anyString());
    }

    @Test
    void onlineFailureWithOfflineUnavailableStillThrows503() {
        when(online.isAvailable()).thenReturn(true);
        when(online.findByWord("hello")).thenThrow(new IllegalStateException("offline"));
        when(offline.isAvailable()).thenReturn(false);

        ApiException error = catchThrowableOfType(
                () -> provider.findByWord("hello"), ApiException.class);
        assertThat(error.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void suggestAndListByPosUseOfflineProvider() {
        when(offline.isAvailable()).thenReturn(true);
        DictionaryDtos.Suggestion suggestion = new DictionaryDtos.Suggestion(
                1L, "apple", "", "", "n. 苹果");
        DictionaryDtos.WordBrief brief = new DictionaryDtos.WordBrief(
                2L, "quick", "adj", "adj. 快的", 1);
        when(offline.suggest("app", 5)).thenReturn(List.of(suggestion));
        when(offline.listByPos("adj", 10)).thenReturn(List.of(brief));

        assertThat(provider.suggest("app", 5)).containsExactly(suggestion);
        assertThat(provider.listByPos("adj", 10)).containsExactly(brief);
        verify(online, never()).listByPos(anyString(), anyInt());
    }
}
