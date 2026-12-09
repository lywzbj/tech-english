package com.techenglish.concept.note;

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
 * Private notes on the global concept lectures. The tree itself is shared, but
 * every query is scoped to the authenticated user.
 */
@RestController
@RequestMapping("/api/v1/concepts")
@RequiredArgsConstructor
public class ConceptNoteController {

    private final ConceptNoteService noteService;

    @GetMapping("/nodes/{nodeId}/notes")
    public ConceptNoteDtos.NoteListResponse list(@AuthenticationPrincipal AuthUser user,
                                                 @PathVariable Long nodeId) {
        return noteService.list(user.id(), nodeId);
    }

    @PostMapping("/nodes/{nodeId}/notes")
    public ConceptNoteDtos.NoteDto create(@AuthenticationPrincipal AuthUser user,
                                          @PathVariable Long nodeId,
                                          @Valid @RequestBody ConceptNoteDtos.CreateRequest request) {
        return noteService.create(user.id(), nodeId, request);
    }

    @PutMapping("/notes/{noteId}")
    public ConceptNoteDtos.NoteDto update(@AuthenticationPrincipal AuthUser user,
                                          @PathVariable Long noteId,
                                          @Valid @RequestBody ConceptNoteDtos.UpdateRequest request) {
        return noteService.update(user.id(), noteId, request);
    }

    @DeleteMapping("/notes/{noteId}")
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable Long noteId) {
        noteService.delete(user.id(), noteId);
    }
}
