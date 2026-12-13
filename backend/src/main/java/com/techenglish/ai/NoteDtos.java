package com.techenglish.ai;

import java.util.List;

/**
 * Structured-output shapes for the {@code note-explain} purpose (reading notes).
 * Everything here is persisted inside {@code reading_note.ai_json}; the service
 * sanitises and clamps the values before storage and injects the source block.
 */
public final class NoteDtos {

    private NoteDtos() {
    }

    public record NotePart(String name, String explanation, String example, String cefrLevel) {
    }

    public record NoteGrammar(String point, String summary, String cefrLevel, String explanation) {
    }

    /** A trap Chinese learners commonly fall into around the selected sentence. */
    public record NoteMistake(String wrong, String right, String explanation) {
    }

    /** Mirror of prompts/note-explain/v2-system.md's JSON shape. */
    public record NoteExplainPayload(
            String translation,
            String meaning,
            String structure,
            List<NotePart> grammarPoints,
            List<NotePart> collocations,
            List<NotePart> phrases,
            List<NoteMistake> commonMistakes,
            NoteGrammar grammar
    ) {
    }

    /** Payload plus the provenance written onto the note row. */
    public record NoteExplainResponse(
            String provider,
            String model,
            String promptVersion,
            NoteExplainPayload payload
    ) {
    }
}
