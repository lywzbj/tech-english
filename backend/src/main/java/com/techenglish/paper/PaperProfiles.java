package com.techenglish.paper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Fixed blueprints for the three grammar challenge papers.
 *
 * <p>Difficulty is defined by two dimensions, both encoded here: the ratio of
 * basic/medium/complex items and a hard-word budget for the whole paper. The
 * generator is asked for exactly the remaining slots, and only items matching a
 * remaining slot are accepted, so a READY paper always sums to 100 points with
 * the intended composition.
 */
public final class PaperProfiles {

    public static final int TOTAL_POINTS = 100;
    public static final int BATCH_SIZE = 6;

    /** Type weights used to split 100 points across the 12 items. */
    private static final Map<String, Double> TYPE_WEIGHTS = Map.of(
            "MCQ", 1.0,
            "TRANSFORM", 1.5,
            "TRANSLATE", 2.0,
            "PRODUCE", 2.5);

    /** One quota slot: a question type at a difficulty band. */
    public record Slot(String type, QuestionDifficulty difficulty) {
    }

    private PaperProfiles() {
    }

    public static List<Slot> slots(PaperTier tier) {
        List<Slot> slots = new ArrayList<>();
        switch (tier) {
            case BASIC -> {
                add(slots, "MCQ", QuestionDifficulty.BASIC, 4);
                add(slots, "MCQ", QuestionDifficulty.MEDIUM, 2);
                add(slots, "TRANSFORM", QuestionDifficulty.BASIC, 2);
                add(slots, "TRANSFORM", QuestionDifficulty.MEDIUM, 2);
                add(slots, "TRANSLATE", QuestionDifficulty.BASIC, 1);
                add(slots, "PRODUCE", QuestionDifficulty.BASIC, 1);
            }
            case MEDIUM -> {
                add(slots, "MCQ", QuestionDifficulty.BASIC, 2);
                add(slots, "MCQ", QuestionDifficulty.MEDIUM, 2);
                add(slots, "TRANSFORM", QuestionDifficulty.BASIC, 1);
                add(slots, "TRANSFORM", QuestionDifficulty.MEDIUM, 2);
                add(slots, "TRANSFORM", QuestionDifficulty.COMPLEX, 1);
                add(slots, "TRANSLATE", QuestionDifficulty.MEDIUM, 1);
                add(slots, "TRANSLATE", QuestionDifficulty.COMPLEX, 1);
                add(slots, "PRODUCE", QuestionDifficulty.MEDIUM, 1);
                add(slots, "PRODUCE", QuestionDifficulty.COMPLEX, 1);
            }
            case CHALLENGE -> {
                add(slots, "MCQ", QuestionDifficulty.MEDIUM, 2);
                add(slots, "TRANSFORM", QuestionDifficulty.MEDIUM, 1);
                add(slots, "TRANSFORM", QuestionDifficulty.COMPLEX, 2);
                add(slots, "TRANSLATE", QuestionDifficulty.COMPLEX, 3);
                add(slots, "PRODUCE", QuestionDifficulty.MEDIUM, 1);
                add(slots, "PRODUCE", QuestionDifficulty.COMPLEX, 3);
            }
        }
        return List.copyOf(slots);
    }

    private static void add(List<Slot> slots, String type, QuestionDifficulty difficulty, int count) {
        for (int i = 0; i < count; i++) {
            slots.add(new Slot(type, difficulty));
        }
    }

    public static int questionCount(PaperTier tier) {
        return slots(tier).size();
    }

    public static int hardWordMin(PaperTier tier) {
        return switch (tier) {
            case BASIC -> 0;
            case MEDIUM -> 5;
            case CHALLENGE -> 10;
        };
    }

    public static int hardWordMax(PaperTier tier) {
        return switch (tier) {
            case BASIC -> 4;
            case MEDIUM -> 9;
            case CHALLENGE -> 99;
        };
    }

    public static String hardWordHint(PaperTier tier) {
        return switch (tier) {
            case BASIC -> "全卷不重复难词 0-4 个；每题最多 1 个，尽量用常见词。";
            case MEDIUM -> "全卷不重复难词 5-9 个；每题 0-2 个，允许技术文档常见词。";
            case CHALLENGE -> "全卷不重复难词至少 10 个；每题 1-3 个，使用真实技术语境里的进阶词。";
        };
    }

    /** JSON array of the remaining slots, grouped by type + difficulty. */
    public static String slotsJson(List<Slot> slots) {
        List<Slot> ordered = slots.stream()
                .sorted(Comparator.comparing(Slot::type).thenComparing(Slot::difficulty))
                .toList();
        StringBuilder json = new StringBuilder("[");
        int i = 0;
        while (i < ordered.size()) {
            Slot head = ordered.get(i);
            int count = 0;
            while (i < ordered.size()
                    && ordered.get(i).type().equals(head.type())
                    && ordered.get(i).difficulty() == head.difficulty()) {
                count++;
                i++;
            }
            if (json.length() > 1) {
                json.append(',');
            }
            json.append("{\"type\":\"").append(head.type())
                    .append("\",\"difficulty\":\"").append(head.difficulty())
                    .append("\",\"levelMin\":").append(head.difficulty().minLevel())
                    .append(",\"levelMax\":").append(head.difficulty().maxLevel())
                    .append(",\"count\":").append(count).append('}');
        }
        return json.append(']').toString();
    }

    /**
     * Splits 100 points across the given item types using the type weights and
     * the largest-remainder method, so every paper totals exactly 100.
     */
    public static List<Integer> allocatePoints(List<String> types) {
        if (types.isEmpty()) {
            return List.of();
        }
        double totalWeight = types.stream()
                .mapToDouble(type -> TYPE_WEIGHTS.getOrDefault(upper(type), 1.0))
                .sum();
        int[] points = new int[types.size()];
        double[] remainders = new double[types.size()];
        int assigned = 0;
        for (int i = 0; i < types.size(); i++) {
            double raw = TOTAL_POINTS * TYPE_WEIGHTS.getOrDefault(upper(types.get(i)), 1.0) / totalWeight;
            points[i] = (int) Math.floor(raw);
            remainders[i] = raw - points[i];
            assigned += points[i];
        }
        List<Integer> order = IntStream.range(0, types.size()).boxed()
                .sorted(Comparator.comparingDouble((Integer i) -> remainders[i])
                        .reversed()
                        .thenComparingInt(i -> i))
                .toList();
        int remaining = TOTAL_POINTS - assigned;
        for (int k = 0; k < remaining && k < order.size(); k++) {
            points[order.get(k)]++;
        }
        return Arrays.stream(points).boxed().toList();
    }

    private static String upper(String type) {
        return type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
    }
}
