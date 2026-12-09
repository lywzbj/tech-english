package com.techenglish.seed;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.wordform.WordFormCategory;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class WordFormSeedDataTest {

    private final List<WordFormSeedData.Prepared> seeds =
            WordFormSeedData.load(new ObjectMapper());

    @Test
    void loadsEveryCategoryWithAtLeastTwentyItems() {
        Map<WordFormCategory, Long> counts = seeds.stream()
                .collect(Collectors.groupingBy(WordFormSeedData.Prepared::category,
                        Collectors.counting()));

        assertThat(counts.keySet()).containsExactlyInAnyOrder(WordFormCategory.values());
        assertThat(counts.values()).allSatisfy(count -> assertThat(count).isGreaterThanOrEqualTo(20));
        assertThat(seeds.size()).isGreaterThanOrEqualTo(250);
    }

    @Test
    void itemKeysAndPromptsAreUniqueAndComplete() {
        Set<String> keys = seeds.stream()
                .map(WordFormSeedData.Prepared::itemKey)
                .collect(Collectors.toSet());

        assertThat(keys).hasSize(seeds.size());
        assertThat(seeds).allSatisfy(seed -> {
            assertThat(seed.prompt()).matches("^(写出|判断).+");
            assertThat(seed.answer()).isNotBlank();
            assertThat(seed.explanation()).isNotBlank();
            assertThat(seed.accepted()).anySatisfy(value ->
                    assertThat(value.toLowerCase()).isEqualTo(seed.answer().toLowerCase()));
        });
    }

    @Test
    void countabilityItemsExposeTheirOptions() {
        List<WordFormSeedData.Prepared> countability = seeds.stream()
                .filter(seed -> seed.category() == WordFormCategory.NOUN_COUNTABILITY)
                .toList();

        assertThat(countability).isNotEmpty().allSatisfy(seed -> {
            assertThat(seed.options()).hasSizeGreaterThanOrEqualTo(2);
            assertThat(seed.options()).contains(seed.answer());
        });
    }

    @Test
    void adjectiveAdverbItemsCarryBothDirections() {
        List<WordFormSeedData.Prepared> items = seeds.stream()
                .filter(seed -> seed.category() == WordFormCategory.ADJ_ADVERB)
                .toList();

        assertThat(items).anySatisfy(seed ->
                assertThat(seed.prompt()).contains("的副词形式"));
        assertThat(items).anySatisfy(seed ->
                assertThat(seed.prompt()).contains("的形容词形式"));
    }
}
