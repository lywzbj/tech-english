package com.techenglish.question;

import java.util.Locale;
import java.util.Set;

/**
 * Question types across every domain. Stored as text on {@link Question#getType()};
 * the grammar generator only emits MCQ/TRANSFORM/TRANSLATE/PRODUCE, the reading
 * seeder only MCQ/TRUE_FALSE today, and the AI judge grades the three subjective
 * (typed-answer) types while MCQ/TRUE_FALSE compare against an option text.
 *
 * <p>The exam-paper importer additionally emits {@code FILL_BLANK} (one blank per
 * question, compared locally against {@code ~}-separated accepted answers),
 * {@code WRITING} (graded by AI on the question's score scale), and the composite
 * types {@code CLOZE}/{@code READING}/{@code DIALOGUE}/{@code WORD_FORM} — one
 * shared passage or dialogue ({@link Question#getMaterial()}), an optional
 * shared word bank, and sub-questions in {@link Question#getSubQuestionsJson()},
 * each scored partially and summed.
 */
public enum QuestionType {
    MCQ,
    TRUE_FALSE,
    HEADING,
    SHORT_ANSWER,
    TRANSFORM,
    TRANSLATE,
    PRODUCE,
    FILL_BLANK,
    WRITING,
    CLOZE,
    READING,
    DIALOGUE,
    WORD_FORM;

    /** 复合题：一篇材料 + 多个小题，逐小题判分后求和。 */
    public static final Set<String> COMPOSITE = Set.of("CLOZE", "READING", "DIALOGUE", "WORD_FORM");

    public static boolean isComposite(String type) {
        return type != null && COMPOSITE.contains(type.trim().toUpperCase(Locale.ROOT));
    }

    /** Types whose judgement needs the model: typed free-text answers scored by AI. */
    public static final Set<String> SUBJECTIVE = Set.of("TRANSFORM", "TRANSLATE", "PRODUCE", "WRITING");

    public static boolean isSubjective(String type) {
        return type != null && SUBJECTIVE.contains(type.trim().toUpperCase(Locale.ROOT));
    }
}
