package com.techenglish.concept.exercise;

import com.techenglish.identity.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Private notes on questions inside the authenticated learner's own concept
 * exercise attempt records. Every query is scoped to the current user.
 */
@RestController
@RequestMapping("/api/v1/concepts")
@RequiredArgsConstructor
public class ConceptExerciseNoteController {

    private final ConceptExerciseNoteService noteService;

    @GetMapping("/exercises/{setId}/attempts/{attemptId}/notes")
    public ConceptExerciseNoteDtos.NoteListResponse list(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable Long setId,
            @PathVariable Long attemptId) {
        return noteService.list(user.id(), setId, attemptId);
    }

    @PostMapping("/exercises/{setId}/attempts/{attemptId}/notes")
    public ConceptExerciseNoteDtos.NoteDto create(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable Long setId,
            @PathVariable Long attemptId,
            @Valid @RequestBody ConceptExerciseNoteDtos.CreateRequest request) {
        return noteService.create(user.id(), setId, attemptId, request);
    }

    @PutMapping("/exercise-notes/{noteId}")
    public ConceptExerciseNoteDtos.NoteDto update(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable Long noteId,
            @Valid @RequestBody ConceptExerciseNoteDtos.UpdateRequest request) {
        return noteService.update(user.id(), noteId, request);
    }

    @DeleteMapping("/exercise-notes/{noteId}")
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable Long noteId) {
        noteService.delete(user.id(), noteId);
    }
}
