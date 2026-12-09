package com.techenglish.concept.exercise;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns sub-point weights into a concrete item allocation for one AI section.
 *
 * <p>Allocation is intentionally advisory: the paper's type mix (MCQ / cloze /
 * reading) is fixed by {@link ConceptExerciseDifficulty}, so the model cannot be
 * forced to hit every count exactly without fragile retries. The prompt still
 * receives a deterministic target derived from the learner's wrong-answer rate,
 * which is what shifts the next paper toward weak points.
 */
final class ConceptSubPointPlanner {

    private ConceptSubPointPlanner() {
    }

    /**
     * Largest-remainder allocation. Every label gets one slot when there are
     * enough slots; the rest follows the weights. With fewer slots than labels,
     * the heaviest labels win.
     */
    static Map<String, Integer> allocate(List<ConceptSubPointStats> stats, int slots) {
        Map<String, Integer> allocation = new LinkedHashMap<>();
        if (stats.isEmpty() || slots <= 0) {
            return allocation;
        }
        if (slots <= stats.size()) {
            stats.stream()
                    .sorted(Comparator.comparingDouble(ConceptSubPointStats::weight).reversed())
                    .limit(slots)
                    .forEach(stat -> allocation.put(stat.label(), 1));
            return allocation;
        }

        for (ConceptSubPointStats stat : stats) {
            allocation.put(stat.label(), 1);
        }
        int remaining = slots - stats.size();
        double totalWeight = stats.stream().mapToDouble(ConceptSubPointStats::weight).sum();
        if (remaining <= 0 || totalWeight <= 0) {
            return allocation;
        }

        List<Map.Entry<ConceptSubPointStats, Double>> remainders = new ArrayList<>();
        int assigned = 0;
        for (ConceptSubPointStats stat : stats) {
            double exact = remaining * stat.weight() / totalWeight;
            int extra = (int) Math.floor(exact);
            allocation.merge(stat.label(), extra, Integer::sum);
            assigned += extra;
            remainders.add(Map.entry(stat, exact - extra));
        }
        remainders.sort(Map.Entry.<ConceptSubPointStats, Double>comparingByValue().reversed()
                .thenComparing(entry -> entry.getKey().label()));
        int leftover = remaining - assigned;
        for (int i = 0; i < leftover && i < remainders.size(); i++) {
            allocation.merge(remainders.get(i).getKey().label(), 1, Integer::sum);
        }
        return allocation;
    }

    /**
     * Prompt block: exact labels, historical accuracy, weight and target count.
     * The model is told to copy the label character-for-character into
     * {@code subPoint}.
     */
    static String promptBlock(List<ConceptSubPointStats> stats, int slots) {
        Map<String, Integer> allocation = allocate(stats, slots);
        StringBuilder block = new StringBuilder();
        block.append("Use exactly one of these labels for every item's `subPoint` field")
                .append(" (copy the text character-for-character):\n");
        boolean anyAttempt = false;
        for (ConceptSubPointStats stat : stats) {
            int target = allocation.getOrDefault(stat.label(), 0);
            block.append("- ").append(stat.label()).append(" | ");
            if (stat.attempts() == 0) {
                block.append("尚无练习记录");
            } else {
                anyAttempt = true;
                block.append("历史 ").append(stat.correct()).append('/').append(stat.attempts())
                        .append("（正确率 ").append(stat.accuracy()).append("%）");
            }
            block.append(" | 权重 ").append(formatWeight(stat.weight()))
                    .append(" | 本节目标 ").append(target).append(" 题");
            if (stat.weak()) {
                block.append(" | 薄弱项，优先覆盖");
            }
            block.append('\n');
        }
        block.append(anyAttempt
                ? "Points marked 薄弱项 are the learner's current weak spots; allocate more items to them."
                : "There is no practice history yet; spread items evenly across the labels.");
        return block.toString().strip();
    }

    private static String formatWeight(double weight) {
        return String.format(Locale.ROOT, "%.2f", weight);
    }
}
