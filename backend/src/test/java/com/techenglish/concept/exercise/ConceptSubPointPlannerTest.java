package com.techenglish.concept.exercise;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ConceptSubPointPlannerTest {

    @Test
    void allocatesEveryLabelWhenThereAreEnoughSlots() {
        List<ConceptSubPointStats> stats = List.of(
                new ConceptSubPointStats("可数性", 0, 0),
                new ConceptSubPointStats("复数", 0, 0),
                new ConceptSubPointStats("所有格", 0, 0));

        Map<String, Integer> allocation = ConceptSubPointPlanner.allocate(stats, 9);

        assertThat(allocation).containsOnlyKeys("可数性", "复数", "所有格");
        assertThat(allocation.values()).allMatch(value -> value >= 1);
        assertThat(allocation.values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(9);
    }

    @Test
    void givesMoreSlotsToTheWeakestPoint() {
        List<ConceptSubPointStats> stats = List.of(
                new ConceptSubPointStats("可数性", 4, 4),
                new ConceptSubPointStats("复数", 4, 1),
                new ConceptSubPointStats("所有格", 4, 0));

        Map<String, Integer> allocation = ConceptSubPointPlanner.allocate(stats, 10);

        assertThat(allocation.get("所有格")).isGreaterThan(allocation.get("可数性"));
        assertThat(allocation.values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(10);
    }

    @Test
    void picksTheHeaviestLabelsWhenSlotsAreScarce() {
        List<ConceptSubPointStats> stats = List.of(
                new ConceptSubPointStats("可数性", 4, 4),
                new ConceptSubPointStats("复数", 4, 0),
                new ConceptSubPointStats("所有格", 4, 0));

        Map<String, Integer> allocation = ConceptSubPointPlanner.allocate(stats, 2);

        assertThat(allocation).hasSize(2);
        assertThat(allocation).containsKeys("复数", "所有格");
    }

    @Test
    void promptBlockMarksWeakPointsAndExactLabels() {
        List<ConceptSubPointStats> stats = List.of(
                new ConceptSubPointStats("可数性", 4, 4),
                new ConceptSubPointStats("所有格", 4, 1));

        String block = ConceptSubPointPlanner.promptBlock(stats, 9);

        assertThat(block)
                .contains("subPoint")
                .contains("- 可数性")
                .contains("- 所有格")
                .contains("薄弱项")
                .contains("历史 1/4")
                .contains("本节目标");
    }

    @Test
    void weakNeedsAtLeastTwoAttempts() {
        assertThat(new ConceptSubPointStats("所有格", 1, 0).weak()).isFalse();
        assertThat(new ConceptSubPointStats("所有格", 2, 0).weak()).isTrue();
        assertThat(new ConceptSubPointStats("所有格", 4, 3).accuracy()).isEqualTo(75);
        assertThat(new ConceptSubPointStats("所有格", 4, 3).weak()).isFalse();
    }
}
