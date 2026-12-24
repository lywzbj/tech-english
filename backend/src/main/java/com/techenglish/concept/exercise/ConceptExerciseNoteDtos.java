package com.techenglish.concept.exercise;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** Wire DTOs for private notes attached to questions in an attempt record. */
public final class ConceptExerciseNoteDtos {

    private ConceptExerciseNoteDtos() {
    }

    public record CreateRequest(
            @NotNull @Min(0) Integer questionIndex,
            @NotBlank @Size(max = 2000) String content
    ) {
    }

    public record UpdateRequest(
            @NotBlank @Size(max = 2000) String content
    ) {
    }

    public record NoteDto(
            Long id,
            Long attemptId,
            int questionIndex,
            String content,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record NoteListResponse(List<NoteDto> notes) {
    }
}
