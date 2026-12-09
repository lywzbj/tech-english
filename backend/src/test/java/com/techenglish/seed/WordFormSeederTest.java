package com.techenglish.seed;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WordFormSeederTest {

    private final WordFormItemRepository itemRepository = mock(WordFormItemRepository.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final WordFormSeeder seeder = new WordFormSeeder(itemRepository, objectMapper);
    private final List<WordFormSeedData.Prepared> seeds = WordFormSeedData.load(objectMapper);

    @Test
    void insertsTheWholeBankWhenTheTableIsEmpty() {
        when(itemRepository.findByDeletedOrderByIdAsc(0)).thenReturn(List.of());
        stubSaveAll();

        seeder.run(new DefaultApplicationArguments(new String[0]));

        List<WordFormItem> saved = captureSaved();
        assertThat(saved).hasSize(seeds.size());
        assertThat(saved).extracting(WordFormItem::getItemKey).doesNotHaveDuplicates();
        assertThat(saved).allSatisfy(item -> {
            assertThat(item.getPrompt()).isNotBlank();
            assertThat(item.getAnswer()).isNotBlank();
            assertThat(item.getAcceptedJson()).contains(item.getAnswer());
        });
    }

    @Test
    void updatesAnExistingRowByItemKeyInsteadOfDuplicatingIt() {
        WordFormSeedData.Prepared first = seeds.get(0);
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
    void leavesRowsThatAreNoLongerInTheSeedAlone() {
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
