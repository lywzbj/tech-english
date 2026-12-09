package com.techenglish.ai;

import java.util.List;

/**
 * DTOs for the concept-knowledge exercise generator (概念知识习题出题).
 * Mirrors the JSON shape of prompts/concept-exercise-gen/v1-system.md.
 *
 * <p>One item is either a single question ({@code MCQ} / {@code TRUE_FALSE} /
 * {@code PRODUCE} / {@code TRANSFORM}) or a composite passage
 * ({@code CLOZE} / {@code READING}) carrying {@code material} plus
 * {@code subQuestions}. The service validates every field before persisting
 * anything; answers never ride along with the client-facing set view.
 */
public final class ConceptGenDtos {

    private ConceptGenDtos() {
    }

    /** One sub-question of a cloze / reading passage; options hold the four choices. */
    public record GenSubQuestion(
            String stem,
            List<String> options,
            String answer,
            String explanation
    ) {
    }

    /**
     * One generated item. For single questions {@code material} is blank and
     * {@code subQuestions} is empty; for composites {@code options} is empty and
     * the answers live on the sub-questions.
     *
     * <p>{@code subPoint} is an exact label from the lecture's section list. It is
     * internal metadata for weak-point weighting and is never sent to the client
     * before grading.
     */
    public record GenItem(
            String type,
            String prompt,
            List<String> options,
            String answer,
            String explanation,
            String material,
            List<GenSubQuestion> subQuestions,
            String subPoint
    ) {
    }

    /** Spring AI structured-output target for the concept-exercise-gen purpose. */
    public record Payload(List<GenItem> items) {
    }

    /** Validated model output plus provenance, straight from the gateway. */
    public record Response(
            String provider,
            String model,
            String promptVersion,
            List<GenItem> items
    ) {
    }
}
