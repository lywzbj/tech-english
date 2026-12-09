package com.techenglish.concept.note;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class ConceptNoteDtos {

    private ConceptNoteDtos() {
    }

    /** selectedText null/blank means a whole-node note; content is always required. */
    public record CreateRequest(
            @NotBlank @Size(max = 20) String noteType,
            @Size(max = 800) String selectedText,
            @Size(max = 1200) String contextText,
            @Size(max = 200) String headingId,
            @Size(max = 240) String headingText,
            Integer blockIndex,
            @NotBlank @Size(max = 2000) String content
    ) {
    }

    /** Only the label and the user's text can change; the anchor stays put. */
    public record UpdateRequest(
            @NotBlank @Size(max = 20) String noteType,
            @NotBlank @Size(max = 2000) String content
    ) {
    }

    public record NoteDto(
            Long id,
            String noteType,
            String selectedText,
            String contextText,
            String headingId,
            String headingText,
            Integer blockIndex,
            String content,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record NoteListResponse(List<NoteDto> notes) {
    }
}
