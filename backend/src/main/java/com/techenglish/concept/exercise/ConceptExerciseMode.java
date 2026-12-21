package com.techenglish.concept.exercise;

/**
 * How a concept-practice paper was produced. {@link #FULL} is the legacy
 * web-generated paper with all six question types; {@link #QUICK} is the short
 * objective-only paper generated on the Android app from a server-built prompt;
 * {@link #MEMORY} is the web recall practice focused on memorizing lecture key
 * points with multiple-choice, fill-in-blank and sentence-making items.
 */
public enum ConceptExerciseMode {
    FULL,
    QUICK,
    MEMORY
}
