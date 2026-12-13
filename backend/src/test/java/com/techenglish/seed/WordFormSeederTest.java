package com.techenglish.seed;

import com.techenglish.wordform.WordFormBankBuilder;
import com.techenglish.wordform.WordFormCategory;
import com.techenglish.wordform.WordFormItem;
import com.techenglish.wordform.WordFormItemRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Seeder contract on top of a mocked bank builder: the derived bank is inserted
 * in full on an empty table, an existing row is updated by item_key instead of
 * duplicated, and rows that disappear from the bank are left alone so learner
 * progress survives bank regeneration.
 */
class WordFormSeederTest {

    private final WordFormItemRepository itemRepository = mock(WordFormItemRepository.class);
    private final WordFormBankBuilder bankBuilder = mock(WordFormBankBuilder.class);
    private final WordFormSeeder seeder = new WordFormSeeder(itemRepository, bankBuilder);

    private final List<WordFormBankBuilder.Prepared> seeds = List.of(
            prepared("NOUN_PLURAL:-:city", WordFormCategory.NOUN_PLURAL, 3, "city", "cities",
                    "辅音字母 + y 结尾，变 y 为 i 再加 -es。", "写出 city 的复数形式"),
            prepared("VERB_PAST:-:learn", WordFormCategory.VERB_PAST, 1, "learn", "learned",
                    "一般情况下直接加 -ed。", "写出动词 learn 的过去式"),
            prepared("ADJ_ADVERB:ADJ_TO_ADV:happy", WordFormCategory.ADJ_ADVERB, 2, "happy",
                    "happily", "辅音字母 + y 结尾，变 y 为 i 再加 -ly。", "写出形容词 happy 的副词形式"));

    @Test
    void insertsTheWholeBankWhenTheTableIsEmpty() {
        when(bankBuilder.build()).thenReturn(seeds);
        when(itemRepository.findByDeletedOrderByIdAsc(0)).thenReturn(List.of());
        stubSaveAll();

        seeder.run(new DefaultApplicationArguments(new String[0]));

        List<WordFormItem> saved = captureSaved();
        assertThat(saved).hasSize(seeds.size());
        assertThat(saved).extracting(WordFormItem::getItemKey).doesNotHaveDuplicates();
        assertThat(saved).allSatisfy(item -> {
            assertThat(item.getPrompt()).isNotBlank();
            assertThat(item.getAnswer()).isNotBlank();
            assertThat(item.getAcceptedJson()).isEqualTo("[\"" + item.getAnswer() + "\"]");
        });
    }

    @Test
    void updatesAnExistingRowByItemKeyInsteadOfDuplicatingIt() {
        when(bankBuilder.build()).thenReturn(seeds);
        WordFormBankBuilder.Prepared first = seeds.get(0);
        WordFormItem existing = new WordFormItem();
        existing.setId(99L);
        existing.setItemKey(first.itemKey());
        existing.setCategory(WordFormCategory.NOUN_PLURAL);
        existing.setLevel(3);
        existing.setLemma(first.lemma());
        existing.setPrompt("old prompt");
        existing.setAnswer("old");
        existing.setAcceptedJson("[]");
        when(itemRepository.findByDeletedOrderByIdAsc(0)).thenReturn(List.of(existing));
        stubSaveAll();

        seeder.run(new DefaultApplicationArguments(new String[0]));

        List<WordFormItem> saved = captureSaved();
        assertThat(saved).hasSize(seeds.size());
        WordFormItem updated = saved.stream()
                .filter(item -> Long.valueOf(99L).equals(item.getId()))
                .findFirst()
                .orElseThrow();
        assertThat(updated.getItemKey()).isEqualTo(first.itemKey());
        assertThat(updated.getPrompt()).isEqualTo(first.prompt());
        assertThat(updated.getLevel()).isEqualTo(first.level());
    }

    @Test
    void leavesRowsThatAreNoLongerInTheBankAlone() {
        when(bankBuilder.build()).thenReturn(seeds);
        WordFormItem legacy = new WordFormItem();
        legacy.setId(123L);
        legacy.setItemKey("LEGACY:unknown");
        legacy.setCategory(WordFormCategory.NOUN_PLURAL);
        legacy.setLevel(1);
        legacy.setLemma("legacy");
        legacy.setPrompt("legacy prompt");
        legacy.setAnswer("legacy");
        legacy.setAcceptedJson("[]");
        when(itemRepository.findByDeletedOrderByIdAsc(0)).thenReturn(List.of(legacy));
        stubSaveAll();

        seeder.run(new DefaultApplicationArguments(new String[0]));

        List<WordFormItem> saved = captureSaved();
        assertThat(saved).noneMatch(item -> "LEGACY:unknown".equals(item.getItemKey()));
        assertThat(legacy.getPrompt()).isEqualTo("legacy prompt");
    }

    @Test
    void skipsSyncWhenTheDictionaryYieldsNothing() {
        when(bankBuilder.build()).thenReturn(List.of());

        seeder.run(new DefaultApplicationArguments(new String[0]));

        verify(itemRepository, never()).saveAll(any());
    }

    private static WordFormBankBuilder.Prepared prepared(String itemKey, WordFormCategory category,
                                                         int level, String lemma, String answer,
                                                         String explanation, String prompt) {
        return new WordFormBankBuilder.Prepared(category, level, lemma, null, List.of(),
                answer, List.of(answer), explanation, null, prompt, itemKey);
    }

    private void stubSaveAll() {
        when(itemRepository.saveAll(any())).thenAnswer(invocation -> {
            Iterable<WordFormItem> values = invocation.getArgument(0);
            List<WordFormItem> copy = new ArrayList<>();
            values.forEach(copy::add);
            return copy;
        });
    }

    @SuppressWarnings("unchecked")
    private List<WordFormItem> captureSaved() {
        ArgumentCaptor<Iterable<WordFormItem>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(itemRepository).saveAll(captor.capture());
        List<WordFormItem> saved = new ArrayList<>();
        captor.getValue().forEach(saved::add);
        return saved;
    }
}
