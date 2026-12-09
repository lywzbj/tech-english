package com.techenglish.concept.note;

import com.techenglish.common.ApiException;
import com.techenglish.concept.ConceptNode;
import com.techenglish.concept.ConceptNodeRepository;
import com.techenglish.concept.ConceptNodeType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Concept-note contract: notes are user-scoped, anchored notes are de-duplicated
 * by normalised text, whole-node notes stay unanchored, soft-deleted rows revive,
 * and foreign notes are indistinguishable from missing ones.
 */
class ConceptNoteServiceTest {

    private static final long USER_ID = 1L;
    private static final long NODE_ID = 7L;

    private final ConceptNoteRepository noteRepository = mock(ConceptNoteRepository.class);
    private final ConceptNodeRepository nodeRepository = mock(ConceptNodeRepository.class);
    private final ConceptNoteService service = new ConceptNoteService(noteRepository, nodeRepository);

    private ConceptNode knowledgeNode() {
        ConceptNode node = new ConceptNode();
        node.setId(NODE_ID);
        node.setNodeType(ConceptNodeType.KNOWLEDGE);
        node.setName("一般现在时");
        node.setContentMd("# 一般现在时\n\n表示习惯性动作。");
        return node;
    }

    private ConceptNode directoryNode() {
        ConceptNode node = new ConceptNode();
        node.setId(NODE_ID);
        node.setNodeType(ConceptNodeType.DIRECTORY);
        node.setName("时态");
        return node;
    }

    private void stubNode(ConceptNode node) {
        when(nodeRepository.findById(NODE_ID)).thenReturn(Optional.of(node));
    }

    private void stubSaveEcho() {
        when(noteRepository.save(any(ConceptNote.class))).thenAnswer(call -> {
            ConceptNote note = call.getArgument(0);
            if (note.getId() == null) {
                note.setId(5L);
            }
            return note;
        });
    }

    private void stubNoDuplicate() {
        when(noteRepository.findByUserIdAndConceptNodeIdAndTextHashAndDeleted(
                anyLong(), anyLong(), anyString(), anyInt())).thenReturn(Optional.empty());
        when(noteRepository.findAnyIncludingDeleted(anyLong(), anyLong(), anyString()))
                .thenReturn(Optional.empty());
    }

    private ConceptNoteDtos.CreateRequest anchored(String type, String text) {
        return new ConceptNoteDtos.CreateRequest(
                type, text, "Context sentence.", "h-present-simple", "一般现在时", 3, "note");
    }

    private ConceptNoteDtos.CreateRequest whole(String type) {
        return new ConceptNoteDtos.CreateRequest(type, null, null, null, null, null, "整节心得");
    }

    @Test
    void createAnchoredNoteStoresHashAnchorAndNormalisedText() {
        stubNode(knowledgeNode());
        stubNoDuplicate();
        stubSaveEcho();

        ConceptNoteDtos.NoteDto result = service.create(USER_ID, NODE_ID,
                anchored("SUPPLEMENT", "  He\n goes   to school.  "));

        assertThat(result.noteType()).isEqualTo("SUPPLEMENT");
        assertThat(result.selectedText()).isEqualTo("He goes to school.");
        assertThat(result.blockIndex()).isEqualTo(3);
        assertThat(result.headingId()).isEqualTo("h-present-simple");
        assertThat(result.content()).isEqualTo("note");

        ArgumentCaptor<ConceptNote> saved = ArgumentCaptor.forClass(ConceptNote.class);
        verify(noteRepository).save(saved.capture());
        assertThat(saved.getValue().getTextHash()).hasSize(64);
        assertThat(saved.getValue().getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getValue().getConceptNodeId()).isEqualTo(NODE_ID);
    }

    @Test
    void createHashIgnoresCaseAndTypographicQuotes() {
        stubNode(knowledgeNode());
        stubNoDuplicate();
        stubSaveEcho();

        ConceptNoteDtos.NoteDto first = service.create(USER_ID, NODE_ID,
                anchored("SUPPLEMENT", "Don’t “ship” it"));
        ConceptNoteDtos.NoteDto second = service.create(USER_ID, NODE_ID,
                anchored("QUESTION", "don't \"SHIP\" IT"));

        assertThat(first.selectedText()).isEqualTo("Don't \"ship\" it");
        assertThat(second.selectedText()).isEqualTo("don't \"SHIP\" IT");
        // The hash is lower-cased, so both selections share it; the second call
        // would be rejected by a live row in the real repository. Here the mock
        // has no row, so both save; just assert the hashes match.
        ArgumentCaptor<ConceptNote> saved = ArgumentCaptor.forClass(ConceptNote.class);
        verify(noteRepository, times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(0).getTextHash())
                .isEqualTo(saved.getAllValues().get(1).getTextHash());
    }

    @Test
    void createWholeNodeNoteKeepsAnchorFieldsNullAndSkipsDeduplication() {
        stubNode(knowledgeNode());
        stubSaveEcho();

        ConceptNoteDtos.NoteDto result = service.create(USER_ID, NODE_ID, whole("QUESTION"));

        assertThat(result.selectedText()).isNull();
        assertThat(result.blockIndex()).isNull();
        assertThat(result.content()).isEqualTo("整节心得");
        verify(noteRepository, never()).findByUserIdAndConceptNodeIdAndTextHashAndDeleted(
                anyLong(), anyLong(), anyString(), anyInt());
        verify(noteRepository, never()).findAnyIncludingDeleted(
                anyLong(), anyLong(), anyString());
    }

    @Test
    void createRejectsBlankContentAndUnknownType() {
        stubNode(knowledgeNode());

        ConceptNoteDtos.CreateRequest blank = new ConceptNoteDtos.CreateRequest(
                "SUPPLEMENT", "text", null, null, null, null, "   ");
        ApiException blankError = catchThrowableOfType(ApiException.class,
                () -> service.create(USER_ID, NODE_ID, blank));
        assertThat(blankError.getCode()).isEqualTo("EMPTY_NOTE_CONTENT");

        ConceptNoteDtos.CreateRequest unknown = new ConceptNoteDtos.CreateRequest(
                "IDEA", "text", null, null, null, null, "note");
        ApiException typeError = catchThrowableOfType(ApiException.class,
                () -> service.create(USER_ID, NODE_ID, unknown));
        assertThat(typeError.getCode()).isEqualTo("INVALID_NOTE_TYPE");
        verify(noteRepository, never()).save(any(ConceptNote.class));
    }

    @Test
    void createRejectsDirectoryNodeWithoutLecture() {
        stubNode(directoryNode());

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.create(USER_ID, NODE_ID, whole("SUPPLEMENT")));

        assertThat(error.getCode()).isEqualTo("CONCEPT_NOTE_NO_LECTURE");
        verify(noteRepository, never()).save(any(ConceptNote.class));
    }

    @Test
    void createRejectsDuplicatePassage() {
        stubNode(knowledgeNode());
        ConceptNote existing = new ConceptNote();
        existing.setId(9L);
        when(noteRepository.findByUserIdAndConceptNodeIdAndTextHashAndDeleted(
                anyLong(), anyLong(), anyString(), anyInt())).thenReturn(Optional.of(existing));

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.create(USER_ID, NODE_ID, anchored("SUPPLEMENT", "He goes to school.")));

        assertThat(error.getCode()).isEqualTo("CONCEPT_NOTE_EXISTS");
        assertThat(error.getMessage()).contains("#9");
        verify(noteRepository, never()).save(any(ConceptNote.class));
    }

    @Test
    void createRevivesSoftDeletedNoteInsteadOfInserting() {
        stubNode(knowledgeNode());
        stubNoDuplicate();
        ConceptNote softDeleted = new ConceptNote();
        softDeleted.setId(11L);
        softDeleted.setUserId(USER_ID);
        softDeleted.setConceptNodeId(NODE_ID);
        softDeleted.setDeleted(1);
        when(noteRepository.findAnyIncludingDeleted(anyLong(), anyLong(), anyString()))
                .thenReturn(Optional.of(softDeleted));
        stubSaveEcho();

        ConceptNoteDtos.NoteDto result = service.create(USER_ID, NODE_ID,
                anchored("CORRECTION", "He go to school."));

        assertThat(result.id()).isEqualTo(11L);
        assertThat(softDeleted.getDeleted()).isZero();
        assertThat(softDeleted.getSelectedText()).isEqualTo("He go to school.");
        assertThat(softDeleted.getNoteType()).isEqualTo("CORRECTION");
        verify(noteRepository).save(softDeleted);
    }

    @Test
    void updateChangesTypeAndContentButKeepsTheAnchor() {
        ConceptNote note = new ConceptNote();
        note.setId(5L);
        note.setUserId(USER_ID);
        note.setConceptNodeId(NODE_ID);
        note.setNoteType("SUPPLEMENT");
        note.setSelectedText("He goes to school.");
        note.setTextHash("abc");
        note.setBlockIndex(3);
        note.setContent("old");
        when(noteRepository.findByIdAndUserIdAndDeleted(5L, USER_ID, 0))
                .thenReturn(Optional.of(note));
        stubSaveEcho();

        ConceptNoteDtos.NoteDto result = service.update(USER_ID, 5L,
                new ConceptNoteDtos.UpdateRequest("QUESTION", "new"));

        assertThat(result.noteType()).isEqualTo("QUESTION");
        assertThat(result.content()).isEqualTo("new");
        assertThat(result.selectedText()).isEqualTo("He goes to school.");
        assertThat(result.blockIndex()).isEqualTo(3);
    }

    @Test
    void updateAndDeleteRejectForeignNotes() {
        when(noteRepository.findByIdAndUserIdAndDeleted(4L, USER_ID, 0))
                .thenReturn(Optional.empty());

        ApiException updateError = catchThrowableOfType(ApiException.class,
                () -> service.update(USER_ID, 4L, new ConceptNoteDtos.UpdateRequest("QUESTION", "x")));
        assertThat(updateError.getCode()).isEqualTo("CONCEPT_NOTE_NOT_FOUND");

        ApiException deleteError = catchThrowableOfType(ApiException.class,
                () -> service.delete(USER_ID, 4L));
        assertThat(deleteError.getCode()).isEqualTo("CONCEPT_NOTE_NOT_FOUND");
        verify(noteRepository, never()).delete(any(ConceptNote.class));
    }

    @Test
    void deleteSoftDeletesOwnedNote() {
        ConceptNote note = new ConceptNote();
        note.setId(6L);
        note.setUserId(USER_ID);
        when(noteRepository.findByIdAndUserIdAndDeleted(6L, USER_ID, 0))
                .thenReturn(Optional.of(note));

        service.delete(USER_ID, 6L);

        verify(noteRepository).delete(note);
    }

    @Test
    void listIsScopedToCurrentUserAndNode() {
        stubNode(knowledgeNode());
        ConceptNote note = new ConceptNote();
        note.setId(3L);
        note.setUserId(USER_ID);
        note.setConceptNodeId(NODE_ID);
        note.setNoteType("QUESTION");
        note.setContent("为什么这里是复数？");
        when(noteRepository.findByUserIdAndConceptNodeIdAndDeletedOrderByIdAsc(
                eq(USER_ID), eq(NODE_ID), eq(0))).thenReturn(List.of(note));

        ConceptNoteDtos.NoteListResponse response = service.list(USER_ID, NODE_ID);

        assertThat(response.notes()).singleElement()
                .satisfies(dto -> assertThat(dto.content()).isEqualTo("为什么这里是复数？"));
        verify(noteRepository).findByUserIdAndConceptNodeIdAndDeletedOrderByIdAsc(
                USER_ID, NODE_ID, 0);
    }
}
