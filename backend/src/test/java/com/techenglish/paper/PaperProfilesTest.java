package com.techenglish.paper;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class PaperProfilesTest {

    @Test
    void everyTierHasTwelveSlotsWithTheDeclaredComposition() {
        assertProfile(PaperTier.BASIC, Map.of("MCQ", 6, "TRANSFORM", 4, "TRANSLATE", 1, "PRODUCE", 1),
                8, 4, 0);
        assertProfile(PaperTier.MEDIUM, Map.of("MCQ", 4, "TRANSFORM", 4, "TRANSLATE", 2, "PRODUCE", 2),
                3, 6, 3);
        assertProfile(PaperTier.CHALLENGE, Map.of("MCQ", 2, "TRANSFORM", 3, "TRANSLATE", 3, "PRODUCE", 4),
                0, 4, 8);
    }

    @Test
    void typeWeightsSumToExactlyOneHundredForEveryTier() {
        for (PaperTier tier : PaperTier.values()) {
            List<String> types = PaperProfiles.slots(tier).stream()
                    .map(PaperProfiles.Slot::type)
                    .toList();
            List<Integer> points = PaperProfiles.allocatePoints(types);
            assertThat(points).hasSize(12);
            assertThat(points.stream().mapToInt(Integer::intValue).sum())
                    .as("points of " + tier)
                    .isEqualTo(100);
        }

        assertThat(pointsByType(PaperTier.BASIC))
                .containsEntry("MCQ", 6)
                .containsEntry("TRANSFORM", 9)
                .containsEntry("TRANSLATE", 12)
                .containsEntry("PRODUCE", 16);
        assertThat(pointsByType(PaperTier.MEDIUM))
                .containsEntry("MCQ", 5)
                .containsEntry("TRANSFORM", 8)
                .containsEntry("TRANSLATE", 11)
                .containsEntry("PRODUCE", 13);
        assertThat(pointsByType(PaperTier.CHALLENGE))
                .containsEntry("MCQ", 4)
                .containsEntry("TRANSFORM", 7)
                .containsEntry("TRANSLATE", 9)
                .containsEntry("PRODUCE", 11);
    }

    @Test
    void hardWordBudgetsGetHarderByTier() {
        assertThat(PaperProfiles.hardWordMin(PaperTier.BASIC)).isZero();
        assertThat(PaperProfiles.hardWordMax(PaperTier.BASIC)).isEqualTo(4);
        assertThat(PaperProfiles.hardWordMin(PaperTier.MEDIUM)).isEqualTo(5);
        assertThat(PaperProfiles.hardWordMax(PaperTier.MEDIUM)).isEqualTo(9);
        assertThat(PaperProfiles.hardWordMin(PaperTier.CHALLENGE)).isGreaterThanOrEqualTo(10);
    }

    @Test
    void slotJsonGroupsIdenticalSlots() {
        String json = PaperProfiles.slotsJson(PaperProfiles.slots(PaperTier.BASIC));
        assertThat(json).contains("\"type\":\"MCQ\"")
                .contains("\"difficulty\":\"BASIC\"")
                .contains("\"levelMin\":1")
                .contains("\"levelMax\":2")
                .contains("\"count\":4");
    }

    @Test
    void recentRowsForTheSameSlotGetDifferentPointsWhenRemaindersDiffer() {
        // Three basic MCQs: 100/3 = 33.33, so one item must take the extra point.
        List<Integer> points = PaperProfiles.allocatePoints(List.of("MCQ", "MCQ", "MCQ"));
        assertThat(points).containsExactlyInAnyOrder(34, 33, 33);
        assertThat(points.stream().mapToInt(Integer::intValue).sum()).isEqualTo(100);
    }

    private void assertProfile(PaperTier tier, Map<String, Integer> typeCounts,
                               int basic, int medium, int complex) {
        List<PaperProfiles.Slot> slots = PaperProfiles.slots(tier);
        assertThat(slots).hasSize(12);
        Map<String, Integer> byType = slots.stream()
                .collect(Collectors.groupingBy(PaperProfiles.Slot::type, Collectors.summingInt(slot -> 1)));
        assertThat(byType).isEqualTo(typeCounts);
        assertThat(slots.stream().filter(slot -> slot.difficulty() == QuestionDifficulty.BASIC).count())
                .isEqualTo(basic);
        assertThat(slots.stream().filter(slot -> slot.difficulty() == QuestionDifficulty.MEDIUM).count())
                .isEqualTo(medium);
        assertThat(slots.stream().filter(slot -> slot.difficulty() == QuestionDifficulty.COMPLEX).count())
                .isEqualTo(complex);
    }

    private Map<String, Integer> pointsByType(PaperTier tier) {
        List<PaperProfiles.Slot> slots = PaperProfiles.slots(tier);
        List<Integer> points = PaperProfiles.allocatePoints(slots.stream()
                .map(PaperProfiles.Slot::type).toList());
        Map<String, Integer> result = new java.util.LinkedHashMap<>();
        for (int i = 0; i < slots.size(); i++) {
            result.put(slots.get(i).type(), points.get(i));
        }
        return result;
    }
}
