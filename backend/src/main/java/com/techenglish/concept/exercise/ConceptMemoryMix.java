package com.techenglish.concept.exercise;

import java.util.ArrayList;
import java.util.List;

/**
 * Question-count mix for the web "要点记忆练习" mode: 50% multiple choice,
 * 30% fill-in-blank and 20% sentence making, distributed with the largest
 * remainder method so every count from 10 to 30 maps to an exact split.
 *
 * <p>The server computes the mix once and exposes every option through the
 * setup response; generation and tests read the same values, so the preview in
 * the slider always matches what the model is asked to produce.
 */
public final class ConceptMemoryMix {

    public static final int MIN_QUESTIONS = 10;
    public static final int MAX_QUESTIONS = 30;
    public static final int DEFAULT_QUESTIONS = 10;
    private static final int MCQ_WEIGHT = 5;
    private static final int FILL_BLANK_WEIGHT = 3;
    private static final int PRODUCE_WEIGHT = 2;
    private static final int TOTAL_WEIGHT = MCQ_WEIGHT + FILL_BLANK_WEIGHT + PRODUCE_WEIGHT;

    private ConceptMemoryMix() {
    }

    public record Mix(int questionCount, int mcqCount, int fillBlankCount, int produceCount) {
    }

    public static boolean inRange(Integer questionCount) {
        return questionCount != null
                && questionCount >= MIN_QUESTIONS
                && questionCount <= MAX_QUESTIONS;
    }

    /** Exact split for a supported question count; rejects values outside 10..30. */
    public static Mix of(int questionCount) {
        if (questionCount < MIN_QUESTIONS || questionCount > MAX_QUESTIONS) {
            throw new IllegalArgumentException(
                    "Question count must be between " + MIN_QUESTIONS + " and " + MAX_QUESTIONS);
        }
        int[] weights = {MCQ_WEIGHT, FILL_BLANK_WEIGHT, PRODUCE_WEIGHT};
        int[] counts = new int[weights.length];
        double[] remainders = new double[weights.length];
        int assigned = 0;
        for (int i = 0; i < weights.length; i++) {
            int numerator = questionCount * weights[i];
            counts[i] = numerator / TOTAL_WEIGHT;
            remainders[i] = (numerator % TOTAL_WEIGHT) / (double) TOTAL_WEIGHT;
            assigned += counts[i];
        }
        while (assigned < questionCount) {
            int best = -1;
            for (int i = 0; i < weights.length; i++) {
                if (best < 0 || remainders[i] > remainders[best]) {
                    best = i;
                }
            }
            counts[best]++;
            remainders[best] = -1;
            assigned++;
        }
        return new Mix(questionCount, counts[0], counts[1], counts[2]);
    }

    public static List<Mix> all() {
        List<Mix> mixes = new ArrayList<>();
        for (int count = MIN_QUESTIONS; count <= MAX_QUESTIONS; count++) {
            mixes.add(of(count));
        }
        return mixes;
    }
}
