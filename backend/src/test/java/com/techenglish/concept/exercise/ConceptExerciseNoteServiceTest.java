package com.techenglish.concept.exercise;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Concept exercise-record notes: notes live on one question of an owned attempt,
 * every operation is scoped to the current user, notes are one per question,
 * soft-deleted notes revive on re-create, and foreign notes look missing.
 */
class ConceptExerciseNoteServiceTest {

    private static final long USER_ID = 1L;
    private static final long SET_ID = 7L;
    private static final long ATTEMPT_ID = 21L;

    private final ConceptExerciseNoteRepository noteRepository =
            mock(ConceptExerciseNoteRepository.class);
    private final ConceptExerciseAttemptRepository attemptRepository =
            mock(ConceptExerciseAttemptRepository.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ConceptExerciseNoteService service =
            new ConceptExerciseNoteService(noteRepository, attemptRepository, objectMapper);

    private ConceptExerciseAttempt attempt() throws Exception {
        ConceptExerciseAttempt attempt = new ConceptExerciseAttempt();
        attempt.setId(ATTEMPT_ID);
        attempt.setUserId(USER_ID);
        attempt.setSetId(SET_ID);
        List<ConceptExerciseDtos.ResultItem> results = List.of(
                new ConceptExerciseDtos.ResultItem(
                        0, "MCQ", "Which is correct?", List.of("a", "b"), "a", "a",
                        true, 1, 1, "回答正确。", "解析", "RULE", null, List.of(), "虚拟语气"),
                new ConceptExerciseDtos.ResultItem(
                        1, "FILL_BLANK", "She ___ tired.", List.of(), "was", "was~were",
                        true, 1, 1, "回答正确。", "解析", "RULE", null, List.of(), "虚拟语气"));
        attempt.setResultsJson(objectMapper.writeValueAsString(results));
        return attempt;
    }

    private void stubAttempt() throws Exception {
        when(attemptRepository.findByIdAndUserIdAndSetId(ATTEMPT_ID, USER_ID, SET_ID))
                .thenReturn(Optional.of(attempt()));
    }

    private void stubSaveEcho() {
        when(noteRepository.saveAndFlush(any(ConceptExerciseNote.class))).thenAnswer(invocation -> {
            ConceptExerciseNote note = invocation.getArgument(0);
            if (note.getId() == null) {
                note.setId(5L);
            }
            return note;
        });
    }

    private ConceptExerciseNote existingNote(long id) {
        ConceptExerciseNote note = new ConceptExerciseNote();
        note.setId(id);
        note.setUserId(USER_ID);
        note.setAttemptId(ATTEMPT_ID);
        note.setQuestionIndex(0);
        note.setContent("旧笔记");
        return note;
    }

    @Test
    void createStoresNoteForCurrentUserAndQuestion() throws Exception {
        stubAttempt();
        stubSaveEcho();
        when(noteRepository.findByUserIdAndAttemptIdAndQuestionIndexAndDeleted(
                USER_ID, ATTEMPT_ID, 1, 0)).thenReturn(Optional.empty());
        when(noteRepository.findAnyIncludingDeleted(USER_ID, ATTEMPT_ID, 1))
                .thenReturn(Optional.empty());

        ConceptExerciseNoteDtos.NoteDto result = service.create(USER_ID, SET_ID, ATTEMPT_ID,
                new ConceptExerciseNoteDtos.CreateRequest(1, "  注意 were 用于虚拟语气  "));

        assertThat(result.id()).isEqualTo(5L);
        assertThat(result.attemptId()).isEqualTo(ATTEMPT_ID);
        assertThat(result.questionIndex()).isEqualTo(1);
        assertThat(result.content()).isEqualTo("注意 were 用于虚拟语气");

        ArgumentCaptor<ConceptExerciseNote> saved = ArgumentCaptor.forClass(ConceptExerciseNote.class);
        verify(noteRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getValue().getAttemptId()).isEqualTo(ATTEMPT_ID);
        assertThat(saved.getValue().getQuestionIndex()).isEqualTo(1);
        assertThat(saved.getValue().getDeleted()).isZero();
    }

    @Test
    void createRejectsQuestionMissingFromSnapshot() throws Exception {
        stubAttempt();

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.create(USER_ID, SET_ID, ATTEMPT_ID,
                        new ConceptExerciseNoteDtos.CreateRequest(9, "note")));

        assertThat(error.getCode()).isEqualTo("CONCEPT_EXERCISE_NOTE_QUESTION_INVALID");
        verify(noteRepository, never()).saveAndFlush(any(ConceptExerciseNote.class));
    }

    @Test
    void createRejectsAttemptNotOwnedOrFromAnotherSet() {
        when(attemptRepository.findByIdAndUserIdAndSetId(ATTEMPT_ID, USER_ID, SET_ID))
                .thenReturn(Optional.empty());

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.create(USER_ID, SET_ID, ATTEMPT_ID,
                        new ConceptExerciseNoteDtos.CreateRequest(0, "note")));

        assertThat(error.getCode()).isEqualTo("CONCEPT_ATTEMPT_NOT_FOUND");
        verify(noteRepository, never()).saveAndFlush(any(ConceptExerciseNote.class));
    }

    @Test
    void createRejectsDuplicateNoteForTheSameQuestion() throws Exception {
        stubAttempt();
        when(noteRepository.findByUserIdAndAttemptIdAndQuestionIndexAndDeleted(
                USER_ID, ATTEMPT_ID, 0, 0)).thenReturn(Optional.of(existingNote(9L)));

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.create(USER_ID, SET_ID, ATTEMPT_ID,
                        new ConceptExerciseNoteDtos.CreateRequest(0, "second note")));

        assertThat(error.getCode()).isEqualTo("CONCEPT_EXERCISE_NOTE_EXISTS");
        verify(noteRepository, never()).saveAndFlush(any(ConceptExerciseNote.class));
    }

    @Test
    void createRevivesSoftDeletedNoteInsteadOfInserting() throws Exception {
        stubAttempt();
        stubSaveEcho();
        ConceptExerciseNote softDeleted = existingNote(11L);
        softDeleted.setDeleted(1);
        when(noteRepository.findByUserIdAndAttemptIdAndQuestionIndexAndDeleted(
                USER_ID, ATTEMPT_ID, 0, 0)).thenReturn(Optional.empty());
        when(noteRepository.findAnyIncludingDeleted(USER_ID, ATTEMPT_ID, 0))
                .thenReturn(Optional.of(softDeleted));

        ConceptExerciseNoteDtos.NoteDto result = service.create(USER_ID, SET_ID, ATTEMPT_ID,
                new ConceptExerciseNoteDtos.CreateRequest(0, "重新记的笔记"));

        assertThat(result.id()).isEqualTo(11L);
        assertThat(softDeleted.getDeleted()).isZero();
        assertThat(softDeleted.getContent()).isEqualTo("重新记的笔记");
        assertThat(softDeleted.getUserId()).isEqualTo(USER_ID);
        verify(noteRepository).saveAndFlush(softDeleted);
    }

    @Test
    void createRejectsBlankAndOverlongContent() throws Exception {
        stubAttempt();

        ApiException blank = catchThrowableOfType(ApiException.class,
                () -> service.create(USER_ID, SET_ID, ATTEMPT_ID,
                        new ConceptExerciseNoteDtos.CreateRequest(0, "   ")));
        assertThat(blank.getCode()).isEqualTo("EMPTY_NOTE_CONTENT");

        String tooLong = "a".repeat(2001);
        ApiException overlong = catchThrowableOfType(ApiException.class,
                () -> service.create(USER_ID, SET_ID, ATTEMPT_ID,
                        new ConceptExerciseNoteDtos.CreateRequest(0, tooLong)));
        assertThat(overlong.getCode()).isEqualTo("CONCEPT_EXERCISE_NOTE_TOO_LONG");
        verify(noteRepository, never()).saveAndFlush(any(ConceptExerciseNote.class));
    }

    @Test
    void listReturnsCurrentUsersNotesForTheAttempt() throws Exception {
        stubAttempt();
        when(noteRepository.findByUserIdAndAttemptIdAndDeletedOrderByQuestionIndexAscIdAsc(
                USER_ID, ATTEMPT_ID, 0)).thenReturn(List.of(existingNote(5L)));

        ConceptExerciseNoteDtos.NoteListResponse response =
                service.list(USER_ID, SET_ID, ATTEMPT_ID);

        assertThat(response.notes()).hasSize(1);
        assertThat(response.notes().get(0).content()).isEqualTo("旧笔记");
        verify(noteRepository).findByUserIdAndAttemptIdAndDeletedOrderByQuestionIndexAscIdAsc(
                USER_ID, ATTEMPT_ID, 0);
    }

    @Test
    void listRejectsForeignAttempt() {
        when(attemptRepository.findByIdAndUserIdAndSetId(ATTEMPT_ID, USER_ID, SET_ID))
                .thenReturn(Optional.empty());

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.list(USER_ID, SET_ID, ATTEMPT_ID));

        assertThat(error.getCode()).isEqualTo("CONCEPT_ATTEMPT_NOT_FOUND");
        verify(noteRepository, never())
                .findByUserIdAndAttemptIdAndDeletedOrderByQuestionIndexAscIdAsc(anyLong(), anyLong(), anyInt());
    }

    @Test
    void updateChangesContentButKeepsQuestionAnchorAndOwner() throws Exception {
        ConceptExerciseNote note = existingNote(5L);
        when(noteRepository.findByIdAndUserIdAndDeleted(5L, USER_ID, 0))
                .thenReturn(Optional.of(note));
        stubSaveEcho();

        ConceptExerciseNoteDtos.NoteDto result = service.update(USER_ID, 5L,
                new ConceptExerciseNoteDtos.UpdateRequest("  新笔记  "));

        assertThat(result.content()).isEqualTo("新笔记");
        assertThat(note.getAttemptId()).isEqualTo(ATTEMPT_ID);
        assertThat(note.getQuestionIndex()).isZero();
        assertThat(note.getUserId()).isEqualTo(USER_ID);
        verify(noteRepository).saveAndFlush(note);
    }

    @Test
    void updateHidesNotesOwnedByAnotherUser() {
        when(noteRepository.findByIdAndUserIdAndDeleted(5L, USER_ID, 0))
                .thenReturn(Optional.empty());

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.update(USER_ID, 5L, new ConceptExerciseNoteDtos.UpdateRequest("改动")));

        assertThat(error.getCode()).isEqualTo("CONCEPT_EXERCISE_NOTE_NOT_FOUND");
        verify(noteRepository, never()).saveAndFlush(any(ConceptExerciseNote.class));
    }

    @Test
    void deleteDelegatesOwnedNoteAndHidesForeignNotes() {
        ConceptExerciseNote note = existingNote(5L);
        when(noteRepository.findByIdAndUserIdAndDeleted(5L, USER_ID, 0))
                .thenReturn(Optional.of(note));

        service.delete(USER_ID, 5L);

        verify(noteRepository).delete(note);

        when(noteRepository.findByIdAndUserIdAndDeleted(6L, USER_ID, 0))
                .thenReturn(Optional.empty());
        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.delete(USER_ID, 6L));
        assertThat(error.getCode()).isEqualTo("CONCEPT_EXERCISE_NOTE_NOT_FOUND");
    }
}
