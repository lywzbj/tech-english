package com.techenglish.concept.exercise;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Fixed composition of one concept-practice paper. The counts are a product
 * promise shown on the difficulty page, so they live in one enum instead of
 * being duplicated by the prompt and the frontend.
 *
 * <p>A composite item (one cloze or reading passage) counts as ONE question but
 * carries several scoring points: {@value #CLOZE_BLANKS} blanks per cloze and
 * {@value #READING_QUESTIONS} questions per reading passage.
 */
public enum ConceptExerciseDifficulty {

    BEGINNER("初级", "初中", "A1-A2", 5, 2, 1, 0, 1, 1, 15),
    INTERMEDIATE("中级", "高中", "B1", 7, 3, 2, 1, 1, 1, 25),
    UPPER_INTERMEDIATE("中高级", "英语四级", "B2", 8, 4, 2, 2, 2, 2, 35),
    ADVANCED("高级", "英语六级", "C1", 10, 5, 3, 3, 2, 2, 45),
    ULTIMATE("终极", "雅思真题难度", "C1-C2", 10, 5, 2, 2, 3, 3, 50);

    public static final int CLOZE_BLANKS = 6;
    public static final int READING_QUESTIONS = 5;

    private final String label;
    private final String target;
    private final String cefrHint;
    private final int mcqCount;
    private final int trueFalseCount;
    private final int produceCount;
    private final int transformCount;
    private final int clozeCount;
    private final int readingCount;
    private final int estimatedMinutes;

    ConceptExerciseDifficulty(String label, String target, String cefrHint,
                              int mcqCount, int trueFalseCount, int produceCount, int transformCount,
                              int clozeCount, int readingCount, int estimatedMinutes) {
        this.label = label;
        this.target = target;
        this.cefrHint = cefrHint;
        this.mcqCount = mcqCount;
        this.trueFalseCount = trueFalseCount;
        this.produceCount = produceCount;
        this.transformCount = transformCount;
        this.clozeCount = clozeCount;
        this.readingCount = readingCount;
        this.estimatedMinutes = estimatedMinutes;
    }

    public String getLabel() {
        return label;
    }

    public String getTarget() {
        return target;
    }

    public String getCefrHint() {
        return cefrHint;
    }

    public int getMcqCount() {
        return mcqCount;
    }

    public int getTrueFalseCount() {
        return trueFalseCount;
    }

    public int getProduceCount() {
        return produceCount;
    }

    public int getTransformCount() {
        return transformCount;
    }

    public int getClozeCount() {
        return clozeCount;
    }

    public int getReadingCount() {
        return readingCount;
    }

    public int getEstimatedMinutes() {
        return estimatedMinutes;
    }

    public int getTotalQuestions() {
        return mcqCount + trueFalseCount + produceCount + transformCount + clozeCount + readingCount;
    }

    /** Scoring points: every single item is 1, every passage is its sub-question count. */
    public int getMaxScore() {
        return mcqCount + trueFalseCount + produceCount + transformCount
                + clozeCount * CLOZE_BLANKS + readingCount * READING_QUESTIONS;
    }

    public int getObjectiveCount() {
        return mcqCount + trueFalseCount + produceCount + transformCount;
    }

    /** CEFR -> recommended level. Only a UI hint; the learner may pick anything. */
    public static ConceptExerciseDifficulty recommendedFor(String cefrLevel) {
        String cefr = cefrLevel == null ? "" : cefrLevel.trim().toUpperCase(Locale.ROOT);
        return switch (cefr) {
            case "A1", "A2" -> BEGINNER;
            case "B1" -> INTERMEDIATE;
            case "B2" -> UPPER_INTERMEDIATE;
            case "C1" -> ADVANCED;
            case "C2" -> ULTIMATE;
            default -> BEGINNER;
        };
    }

    public static List<ConceptExerciseDifficulty> levels() {
        return Arrays.asList(values());
    }

    public static ConceptExerciseDifficulty fromCode(String code) {
        return valueOf(code.trim().toUpperCase(Locale.ROOT));
    }
}
