package com.techenglish.concept.exercise;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConceptMemoryMixTest {

    @Test
    void mapsBoundaryCountsToExpectedSplit() {
        assertThat(ConceptMemoryMix.of(10))
                .isEqualTo(new ConceptMemoryMix.Mix(10, 5, 3, 2));
        assertThat(ConceptMemoryMix.of(20))
                .isEqualTo(new ConceptMemoryMix.Mix(20, 10, 6, 4));
        assertThat(ConceptMemoryMix.of(30))
                .isEqualTo(new ConceptMemoryMix.Mix(30, 15, 9, 6));
    }

    @Test
    void everyCountFromTenToThirtySumsExactlyAndFollowsTheRatio() {
        List<ConceptMemoryMix.Mix> all = ConceptMemoryMix.all();

        assertThat(all).hasSize(21);
        for (ConceptMemoryMix.Mix mix : all) {
            assertThat(mix.mcqCount() + mix.fillBlankCount() + mix.produceCount())
                    .as("total for " + mix.questionCount())
                    .isEqualTo(mix.questionCount());
            assertThat(mix.mcqCount()).as("mcq for " + mix.questionCount()).isPositive();
            assertThat(mix.fillBlankCount()).as("fill blank for " + mix.questionCount()).isPositive();
            assertThat(mix.produceCount()).as("produce for " + mix.questionCount()).isPositive();
            assertThat(mix.mcqCount()).isGreaterThanOrEqualTo(mix.fillBlankCount());
            assertThat(mix.fillBlankCount()).isGreaterThanOrEqualTo(mix.produceCount());
            assertThat(Math.abs(mix.mcqCount() * 10 - mix.questionCount() * 5))
                    .as("mcq ratio for " + mix.questionCount())
                    .isLessThanOrEqualTo(5);
            assertThat(Math.abs(mix.fillBlankCount() * 10 - mix.questionCount() * 3))
                    .as("fill blank ratio for " + mix.questionCount())
                    .isLessThanOrEqualTo(5);
            assertThat(Math.abs(mix.produceCount() * 10 - mix.questionCount() * 2))
                    .as("produce ratio for " + mix.questionCount())
                    .isLessThanOrEqualTo(5);
        }
    }

    @Test
    void rejectsCountsOutsideTheSliderRange() {
        assertThat(ConceptMemoryMix.inRange(9)).isFalse();
        assertThat(ConceptMemoryMix.inRange(31)).isFalse();
        assertThat(ConceptMemoryMix.inRange(null)).isFalse();
        assertThat(ConceptMemoryMix.inRange(10)).isTrue();
        assertThat(ConceptMemoryMix.inRange(30)).isTrue();
        assertThatThrownBy(() -> ConceptMemoryMix.of(9))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ConceptMemoryMix.of(31))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
