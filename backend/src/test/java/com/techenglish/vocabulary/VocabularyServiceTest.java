package com.techenglish.vocabulary;

import com.techenglish.dictionary.DictionaryDtos;
import com.techenglish.dictionary.DictionaryProvider;
import com.techenglish.plan.LearningEventService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VocabularyServiceTest {

    private final VocabEntryRepository entryRepository = mock(VocabEntryRepository.class);
    private final UserVocabRepository userVocabRepository = mock(UserVocabRepository.class);
    private final VocabReviewRepository reviewRepository = mock(VocabReviewRepository.class);
    private final SrsScheduler srsScheduler = mock(SrsScheduler.class);
    private final LearningEventService learningEventService = mock(LearningEventService.class);
    private final DictionaryProvider dictionaryProvider = mock(DictionaryProvider.class);
    private final VocabularyService service = new VocabularyService(
            entryRepository, userVocabRepository, reviewRepository, srsScheduler,
            learningEventService, dictionaryProvider);

    @Test
    void createsReadingSourcedEntryForWordOutsideDictionary() {
        when(entryRepository.findByLemmaIgnoreCase("idempotency")).thenReturn(Optional.empty());
        when(entryRepository.save(any(VocabEntry.class))).thenAnswer(invocation -> {
            VocabEntry entry = invocation.getArgument(0);
            entry.setId(99L);
            return entry;
        });
        when(userVocabRepository.findByUserIdAndVocabId(1L, 99L)).thenReturn(Optional.empty());
        when(userVocabRepository.save(any(UserVocab.class))).thenAnswer(invocation -> {
            UserVocab item = invocation.getArgument(0);
            item.setId(7L);
            return item;
        });

        VocabularyDtos.VocabCard card = service.add(1L, new VocabularyDtos.AddVocabRequest(
                "idempotency", "An operation is idempotent if calling it twice has the same effect.",
                "幂等性", "", null, null, null));

        assertThat(card.userVocabId()).isEqualTo(7L);
        assertThat(card.vocabId()).isEqualTo(99L);
        assertThat(card.lemma()).isEqualTo("idempotency");
        assertThat(card.definitionZh()).isEqualTo("幂等性");
        assertThat(card.contextSentence())
                .isEqualTo("An operation is idempotent if calling it twice has the same effect.");

        ArgumentCaptor<VocabEntry> saved = ArgumentCaptor.forClass(VocabEntry.class);
        verify(entryRepository).save(saved.capture());
        assertThat(saved.getValue().getSource()).isEqualTo("READING");
        assertThat(saved.getValue().getDomain()).isEqualTo("READING");
        assertThat(saved.getValue().getCategory()).isEqualTo("GENERAL");
        verify(learningEventService).record(eq(1L), eq("VOCAB_ADDED"), eq("VOCAB"), eq(99L),
                eq(Map.of("lemma", "idempotency", "origin", "reading")));
    }

    @Test
    void keepsCuratedDefinitionWhenWordExistsInDictionary() {
        VocabEntry seeded = new VocabEntry();
        seeded.setId(5L);
        seeded.setLemma("request");
        seeded.setDefinitionEn("A message sent to a server.");
        seeded.setDefinitionZh("请求");
        when(entryRepository.findByLemmaIgnoreCase("request")).thenReturn(Optional.of(seeded));
        when(userVocabRepository.findByUserIdAndVocabId(1L, 5L)).thenReturn(Optional.empty());
        when(userVocabRepository.save(any(UserVocab.class))).thenAnswer(invocation -> {
            UserVocab item = invocation.getArgument(0);
            item.setId(8L);
            return item;
        });

        VocabularyDtos.VocabCard card = service.add(1L, new VocabularyDtos.AddVocabRequest(
                "request", null, "客户端发来的请求", "", "n.", null, null));

        assertThat(card.definitionZh()).isEqualTo("请求");
        assertThat(card.definitionEn()).isEqualTo("A message sent to a server.");
        verify(entryRepository, never()).save(any(VocabEntry.class));
    }

    @Test
    void lookupFallsBackToOfflineDictionary() {
        when(entryRepository.findByLemmaIgnoreCase("apple")).thenReturn(Optional.empty());
        when(dictionaryProvider.isAvailable()).thenReturn(true);
        when(dictionaryProvider.findByWord("apple")).thenReturn(Optional.of(new DictionaryDtos.Entry(
                11L, "apple", "en", "en2ch", "'æp(ə)l", "'æpl",
                List.of("'æp(ə)l", "'æpl"),
                List.of(new DictionaryDtos.Sense(0, "n. 苹果"), new DictionaryDtos.Sense(1, "n. 苹果树")),
                "youdao-offline")));

        VocabularyDtos.LookupResponse lookup = service.lookup(1L, "apple");

        assertThat(lookup.vocabId()).isNull();
        assertThat(lookup.lemma()).isEqualTo("apple");
        assertThat(lookup.pos()).isEqualTo("n.");
        assertThat(lookup.phonetic()).isEqualTo("/'æp(ə)l/");
        assertThat(lookup.definitionZh()).isEqualTo("苹果 | 苹果树");
        assertThat(lookup.definitionEn()).isEmpty();
        assertThat(lookup.domain()).isEqualTo("OFFLINE");
        assertThat(lookup.inDeck()).isFalse();
    }

    @Test
    void addFromFloatingButtonFillsDefinitionFromOfflineDictionary() {
        when(entryRepository.findByLemmaIgnoreCase("deploy")).thenReturn(Optional.empty());
        when(dictionaryProvider.isAvailable()).thenReturn(true);
        when(dictionaryProvider.findByWord("deploy")).thenReturn(Optional.of(new DictionaryDtos.Entry(
                22L, "deploy", "en", "en2ch", "dɪ'plɒɪ", "dɪ'plɔɪ",
                List.of("dɪ'plɒɪ", "dɪ'plɔɪ"),
                List.of(
                        new DictionaryDtos.Sense(0, "vt. 配置；展开；使疏开"),
                        new DictionaryDtos.Sense(1, "vi. 部署；展开"),
                        new DictionaryDtos.Sense(2, "n. 部署")),
                "youdao-offline")));
        when(entryRepository.save(any(VocabEntry.class))).thenAnswer(invocation -> {
            VocabEntry entry = invocation.getArgument(0);
            entry.setId(99L);
            return entry;
        });
        when(userVocabRepository.findByUserIdAndVocabId(1L, 99L)).thenReturn(Optional.empty());
        when(userVocabRepository.save(any(UserVocab.class))).thenAnswer(invocation -> {
            UserVocab item = invocation.getArgument(0);
            item.setId(7L);
            return item;
        });

        VocabularyDtos.VocabCard card = service.add(1L, new VocabularyDtos.AddVocabRequest(
                "deploy", "We deploy to production every Friday.",
                null, null, null, "exam-practice", "Unit 5"));

        assertThat(card.lemma()).isEqualTo("deploy");
        assertThat(card.pos()).isEqualTo("vt./vi./n.");
        assertThat(card.phonetic()).isEqualTo("/dɪ'plɒɪ/");
        assertThat(card.definitionZh()).isEqualTo("配置；展开；使疏开 | 部署；展开 | 部署");
        assertThat(card.contextSentence()).startsWith("We deploy");

        ArgumentCaptor<VocabEntry> saved = ArgumentCaptor.forClass(VocabEntry.class);
        verify(entryRepository).save(saved.capture());
        assertThat(saved.getValue().getDefinitionZh()).contains("配置");
        assertThat(saved.getValue().getPhonetic()).isEqualTo("/dɪ'plɒɪ/");
        assertThat(saved.getValue().getDomain()).isEqualTo("OFFLINE");
        assertThat(saved.getValue().getSource()).isEqualTo("exam-practice");
    }

    @Test
    void reAddingExistingWordEnrichesItsEmptyDefinitionFromOfflineDictionary() {
        VocabEntry existing = new VocabEntry();
        existing.setId(42L);
        existing.setLemma("article");
        existing.setPos("");
        existing.setPhonetic("");
        existing.setDefinitionZh("");
        existing.setDefinitionEn("");
        existing.setCategory("GENERAL");
        existing.setDomain("READING");
        when(entryRepository.findByLemmaIgnoreCase("article")).thenReturn(Optional.of(existing));
        when(dictionaryProvider.isAvailable()).thenReturn(true);
        when(dictionaryProvider.findByWord("article")).thenReturn(Optional.of(new DictionaryDtos.Entry(
                33L, "article", "en", "en2ch", null, null, List.of(),
                List.of(new DictionaryDtos.Sense(0, "n. 文章；物品；条款")),
                "youdao-offline")));
        when(entryRepository.save(any(VocabEntry.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(userVocabRepository.findByUserIdAndVocabId(1L, 42L)).thenReturn(Optional.empty());
        when(userVocabRepository.save(any(UserVocab.class))).thenAnswer(invocation -> {
            UserVocab item = invocation.getArgument(0);
            item.setId(8L);
            return item;
        });

        VocabularyDtos.VocabCard card = service.add(1L, new VocabularyDtos.AddVocabRequest(
                "article", null, null, null, null, "concept-practice", null));

        assertThat(card.vocabId()).isEqualTo(42L);
        assertThat(card.pos()).isEqualTo("n.");
        assertThat(card.definitionZh()).isEqualTo("文章；物品；条款");
        verify(entryRepository).save(any(VocabEntry.class));
    }
}
