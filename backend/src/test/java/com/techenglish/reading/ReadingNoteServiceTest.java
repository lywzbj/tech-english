package com.techenglish.reading;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.ai.AiGateway;
import com.techenglish.ai.NoteDtos;
import com.techenglish.common.ApiException;
import com.techenglish.plan.LearningEventService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Reading-note contract: AI runs outside the write, an AI failure still saves the
 * note, duplicates are rejected before any model call, cross-user access is a 404,
 * and re-saving a soft-deleted note revives the row instead of inserting.
 */
class ReadingNoteServiceTest {

    private static final long USER_ID = 1L;
    private static final long ARTICLE_ID = 7L;
    private static final String SENTENCE = "The cache that was invalidated doubled the read latency.";

    private final ReadingNoteRepository noteRepository = mock(ReadingNoteRepository.class);
    private final ReadingArticleRepository articleRepository = mock(ReadingArticleRepository.class);
    private final AiGateway aiGateway = mock(AiGateway.class);
    private final LearningEventService learningEventService = mock(LearningEventService.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    private final ReadingNoteService service = new ReadingNoteService(noteRepository, articleRepository,
            aiGateway, learningEventService, objectMapper);

    private ReadingArticle article() {
        ReadingArticle article = new ReadingArticle();
        article.setId(ARTICLE_ID);
        article.setTitle("Scaling Redis");
        article.setCefrLevel("B2");
        return article;
    }

    private ReadingNoteDtos.NoteCreateRequest request(String type, String text) {
        return new ReadingNoteDtos.NoteCreateRequest(type, text, "Context sentence.", "h-scaling", "Scaling", "note");
    }

    private NoteDtos.NoteExplainResponse aiResponse() {
        return new NoteDtos.NoteExplainResponse("mock", "mock-model", "note-explain-v2",
                new NoteDtos.NoteExplainPayload("翻译", "释义", "主句 + 定语从句",
                        List.of(new NoteDtos.NotePart("定语从句", "解释", "example", "B1")),
                        List.of(new NoteDtos.NotePart("take advantage of", "利用", "example", "B1")),
                        List.of(),
                        List.of(new NoteDtos.NoteMistake("wrong sentence", "right sentence", "逗号连接两个句子")),
                        new NoteDtos.NoteGrammar("定语从句", "summary", "B1", "explain")));
    }

    private void stubSaveEcho() {
        when(noteRepository.save(any(ReadingNote.class))).thenAnswer(call -> {
            ReadingNote note = call.getArgument(0);
            if (note.getId() == null) {
                note.setId(5L);
            }
            return note;
        });
    }

    private void stubNoDuplicate() {
        when(noteRepository.findByUserIdAndArticleIdAndNoteTypeAndTextHashAndDeleted(
                anyLong(), anyLong(), anyString(), anyString(), anyInt())).thenReturn(Optional.empty());
        when(noteRepository.findAnyIncludingDeleted(anyLong(), anyLong(), anyString(), anyString()))
                .thenReturn(Optional.empty());
    }

    @Test
    void createPersistsAiExplanationWithServerInjectedSource() throws Exception {
        when(articleRepository.findById(ARTICLE_ID)).thenReturn(Optional.of(article()));
        stubNoDuplicate();
        when(aiGateway.explainNote(anyLong(), anyMap())).thenReturn(aiResponse());
        stubSaveEcho();

        ReadingNoteDtos.NoteSaveResponse response = service.create(USER_ID, ARTICLE_ID,
                request("SENTENCE", SENTENCE));

        assertThat(response.aiGenerated()).isTrue();
        assertThat(response.aiError()).isNull();
        ArgumentCaptor<ReadingNote> saved = ArgumentCaptor.forClass(ReadingNote.class);
        verify(noteRepository).save(saved.capture());
        ReadingNote note = saved.getValue();
        assertThat(note.getNoteType()).isEqualTo("SENTENCE");
        assertThat(note.getTextHash()).hasSize(64);
        assertThat(note.getProvider()).isEqualTo("mock");
        assertThat(note.getPromptVersion()).isEqualTo("note-explain-v2");

        JsonNode aiJson = objectMapper.readTree(note.getAiJson());
        assertThat(aiJson.path("source").path("articleId").asLong()).isEqualTo(ARTICLE_ID);
        assertThat(aiJson.path("source").path("articleTitle").asText()).isEqualTo("Scaling Redis");
        assertThat(aiJson.path("source").path("selectedText").asText()).isEqualTo(SENTENCE);
        assertThat(aiJson.path("structure").asText()).isNotBlank();
        assertThat(aiJson.path("grammarPoints")).hasSize(1);
        assertThat(aiJson.path("collocations").get(0).path("name").asText())
                .isEqualTo("take advantage of");
        assertThat(aiJson.path("commonMistakes").get(0).path("right").asText())
                .isEqualTo("right sentence");

        verify(learningEventService).record(eq(USER_ID), eq("READING_NOTE_CREATED"),
                eq("READING_NOTE"), eq(5L), anyMap());
    }

    @Test
    void createStillSavesNoteWhenAiIsUnavailable() {
        when(articleRepository.findById(ARTICLE_ID)).thenReturn(Optional.of(article()));
        stubNoDuplicate();
        when(aiGateway.explainNote(anyLong(), anyMap()))
                .thenThrow(ApiException.unavailable("AI 服务暂时不可用，请稍后重试"));
        stubSaveEcho();

        ReadingNoteDtos.NoteSaveResponse response = service.create(USER_ID, ARTICLE_ID,
                request("GRAMMAR", "If the index is missing, the planner falls back to a full scan."));

        assertThat(response.aiGenerated()).isFalse();
        assertThat(response.aiError()).contains("AI");
        ArgumentCaptor<ReadingNote> saved = ArgumentCaptor.forClass(ReadingNote.class);
        verify(noteRepository).save(saved.capture());
        assertThat(saved.getValue().getAiJson()).isNull();
        assertThat(saved.getValue().getNoteType()).isEqualTo("GRAMMAR");
    }

    @Test
    void createRejectsDuplicateBeforeCallingTheModel() {
        when(articleRepository.findById(ARTICLE_ID)).thenReturn(Optional.of(article()));
        ReadingNote existing = new ReadingNote();
        existing.setId(9L);
        existing.setUserId(USER_ID);
        when(noteRepository.findByUserIdAndArticleIdAndNoteTypeAndTextHashAndDeleted(
                anyLong(), anyLong(), anyString(), anyString(), anyInt())).thenReturn(Optional.of(existing));

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.create(USER_ID, ARTICLE_ID, request("SENTENCE", SENTENCE)));

        assertThat(error.getCode()).isEqualTo("NOTE_EXISTS");
        assertThat(error.getMessage()).contains("#9");
        verifyNoInteractions(aiGateway);
    }

    @Test
    void createRevivesASoftDeletedNoteInsteadOfInsertingADuplicate() {
        when(articleRepository.findById(ARTICLE_ID)).thenReturn(Optional.of(article()));
        stubNoDuplicate();
        ReadingNote softDeleted = new ReadingNote();
        softDeleted.setId(11L);
        softDeleted.setUserId(USER_ID);
        softDeleted.setArticleId(ARTICLE_ID);
        softDeleted.setNoteType("PHRASE");
        softDeleted.setDeleted(1);
        when(noteRepository.findAnyIncludingDeleted(anyLong(), anyLong(), anyString(), anyString()))
                .thenReturn(Optional.of(softDeleted));
        when(aiGateway.explainNote(anyLong(), anyMap())).thenReturn(aiResponse());
        stubSaveEcho();

        ReadingNoteDtos.NoteSaveResponse response = service.create(USER_ID, ARTICLE_ID,
                request("PHRASE", "take advantage of"));

        assertThat(response.note().id()).isEqualTo(11L);
        assertThat(softDeleted.getDeleted()).isZero();
        assertThat(softDeleted.getSelectedText()).isEqualTo("take advantage of");
        verify(noteRepository).save(softDeleted);
    }

    @Test
    void regenerateRejectsForeignNotes() {
        ReadingNote foreign = new ReadingNote();
        foreign.setId(4L);
        foreign.setUserId(99L);
        when(noteRepository.findById(4L)).thenReturn(Optional.of(foreign));

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.regenerateExplain(USER_ID, 4L));

        assertThat(error.getCode()).isEqualTo("NOTE_NOT_FOUND");
        verifyNoInteractions(aiGateway);
    }

    @Test
    void listIsScopedToTheCurrentUserAndArticle() {
        when(articleRepository.findById(ARTICLE_ID)).thenReturn(Optional.of(article()));
        ReadingNote note = new ReadingNote();
        note.setId(3L);
        note.setUserId(USER_ID);
        note.setNoteType("PHRASE");
        note.setSelectedText("in terms of");
        when(noteRepository.findByUserIdAndArticleIdAndDeletedOrderByIdAsc(USER_ID, ARTICLE_ID, 0))
                .thenReturn(List.of(note));

        ReadingNoteDtos.NoteListResponse response = service.list(USER_ID, ARTICLE_ID);

        assertThat(response.notes()).singleElement()
                .satisfies(dto -> assertThat(dto.selectedText()).isEqualTo("in terms of"));
        verify(noteRepository).findByUserIdAndArticleIdAndDeletedOrderByIdAsc(USER_ID, ARTICLE_ID, 0);
    }
}
