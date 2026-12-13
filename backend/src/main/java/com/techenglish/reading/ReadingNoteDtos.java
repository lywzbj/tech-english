package com.techenglish.reading;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class ReadingNoteDtos {

    private ReadingNoteDtos() {
    }

    public record NoteCreateRequest(
            @NotBlank @Size(max = 20) String noteType,
            @NotBlank @Size(max = 800) String selectedText,
            @Size(max = 1200) String contextText,
            @Size(max = 200) String headingId,
            @Size(max = 240) String headingText,
            @Size(max = 1000) String memo
    ) {
    }

    /**
     * {@code aiJson} is the stored JSON document (source block + translation /
     * meaning / structure / grammarPoints / collocations / phrases /
     * commonMistakes / grammar). Null means the AI explanation has not been
     * generated yet.
     */
    public record NoteDto(
            Long id,
            String noteType,
            String selectedText,
            String contextText,
            String headingId,
            String headingText,
            String memo,
            JsonNode aiJson,
            String promptVersion,
            String provider,
            String model,
            Long grammarTopicId,
            Instant createdAt
    ) {
    }

    public record NoteListResponse(List<NoteDto> notes) {
    }

    /** aiGenerated=false means the note was saved without an AI explanation (still 200). */
    public record NoteSaveResponse(NoteDto note, boolean aiGenerated, String aiError) {
    }

    public record NoteGrammarLinkRequest(@NotNull Long grammarTopicId) {
    }
}
