package com.techenglish.wordform;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WordFormServiceTest {

    private final WordFormItemRepository itemRepository = mock(WordFormItemRepository.class);
    private final WordFormSessionRepository sessionRepository = mock(WordFormSessionRepository.class);
    private final WordFormSessionItemRepository sessionItemRepository =
            mock(WordFormSessionItemRepository.class);
    private final WordFormProgressRepository progressRepository =
            mock(WordFormProgressRepository.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final WordFormService service = new WordFormService(
            itemRepository, sessionRepository, sessionItemRepository, progressRepository, objectMapper);

    @Test
    void gradesAnAcceptedVariantCaseInsensitively() {
        WordFormItem item = item(1L, WordFormCategory.VERB_PAST, 2, "learn", "learned",
                List.of("learned", "learnt"));
        WordFormSession session = session(10L, WordFormMode.CATEGORY, WordFormCategory.VERB_PAST);
        WordFormSessionItem row = row(20L, 10L, 1L, 0);
        stubAnswerLookups(session, row, item);

        WordFormDtos.AnswerResponse response = service.answer(1L, 10L,
                new WordFormDtos.AnswerRequest(1L, "  LEARNT  "));

        assertThat(response.correct()).isTrue();
        assertThat(response.answeredCount()).isEqualTo(1);
        assertThat(response.correctCount()).isEqualTo(1);
        WordFormProgress progress = captureProgress();
        assertThat(progress.getAttempts()).isEqualTo(1);
        assertThat(progress.getCorrectCount()).isEqualTo(1);
        assertThat(progress.getConsecutiveCorrect()).isEqualTo(1);
        assertThat(progress.isEverWrong()).isFalse();
    }

    @Test
    void aWrongAnswerEntersTheMistakeBook() {
        WordFormItem item = item(1L, WordFormCategory.NOUN_PLURAL, 1, "city", "cities", List.of());
        WordFormSession session = session(10L, WordFormMode.CATEGORY, WordFormCategory.NOUN_PLURAL);
        WordFormSessionItem row = row(20L, 10L, 1L, 0);
        stubAnswerLookups(session, row, item);

        WordFormDtos.AnswerResponse response = service.answer(1L, 10L,
                new WordFormDtos.AnswerRequest(1L, "city"));

        assertThat(response.correct()).isFalse();
        WordFormProgress progress = captureProgress();
        assertThat(progress.getAttempts()).isEqualTo(1);
        assertThat(progress.getCorrectCount()).isZero();
        assertThat(progress.getConsecutiveCorrect()).isZero();
        assertThat(progress.isEverWrong()).isTrue();
        assertThat(progress.getLastCorrect()).isFalse();
    }

    @Test
    void twoConsecutiveCorrectAnswersClearTheMistakeBook() {
        WordFormItem item = item(1L, WordFormCategory.NOUN_PLURAL, 1, "city", "cities", List.of());
        WordFormSession session = session(10L, WordFormMode.MISTAKE, WordFormCategory.NOUN_PLURAL);
        WordFormSessionItem row = row(20L, 10L, 1L, 0);
        stubAnswerLookups(session, row, item);

        WordFormProgress progress = new WordFormProgress();
        progress.setUserId(1L);
        progress.setItemId(1L);
        progress.setAttempts(2);
        progress.setCorrectCount(1);
        progress.setConsecutiveCorrect(1);
        progress.setEverWrong(true);
        progress.setLastCorrect(true);
        when(progressRepository.findByUserIdAndItemId(1L, 1L)).thenReturn(Optional.of(progress));
        when(progressRepository.findByUserId(1L)).thenReturn(List.of(progress));

        service.answer(1L, 10L, new WordFormDtos.AnswerRequest(1L, "CITIES"));
        assertThat(progress.getConsecutiveCorrect()).isEqualTo(2);

        when(itemRepository.findByDeletedOrderByIdAsc(0)).thenReturn(List.of(item));
        when(sessionRepository.findByUserIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                eq(1L), any())).thenReturn(List.of());
        when(sessionRepository.findFirstByUserIdAndFinishedAtIsNullOrderByCreatedAtDesc(1L))
                .thenReturn(Optional.empty());
        when(sessionRepository.findTop6ByUserIdAndFinishedAtIsNotNullOrderByFinishedAtDesc(1L))
                .thenReturn(List.of());

        WordFormDtos.OverviewResponse overview = service.overview(1L, null);

        assertThat(overview.mistakeCount()).isZero();
        assertThat(overview.answeredCount()).isEqualTo(3);
        assertThat(overview.correctCount()).isEqualTo(2);
        assertThat(overview.accuracy()).isEqualTo(67);
    }

    @Test
    void aSessionBelongsToOnlyItsOwner() {
        when(sessionRepository.findByIdAndUserId(10L, 99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.detail(99L, 10L))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).getStatus())
                        .isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void mistakeModeOnlyPicksWrongItemsInTheRequestedCategory() {
        WordFormItem pluralWrong = item(1L, WordFormCategory.NOUN_PLURAL, 1, "city", "cities", List.of());
        WordFormItem pastWrong = item(2L, WordFormCategory.VERB_PAST, 1, "go", "went", List.of());
        WordFormItem pluralFresh = item(3L, WordFormCategory.NOUN_PLURAL, 1, "book", "books", List.of());
        when(itemRepository.findByDeletedOrderByIdAsc(0))
                .thenReturn(List.of(pluralWrong, pastWrong, pluralFresh));
        when(progressRepository.findByUserId(1L)).thenReturn(List.of(
                progress(1L, true, 0), progress(2L, true, 0)));
        stubSessionSave();
        stubSessionItemSaveAll();

        WordFormDtos.StartResponse response = service.start(1L,
                new WordFormDtos.StartRequest("MISTAKE", "NOUN_PLURAL", null, 10));

        assertThat(response.totalQuestions()).isEqualTo(1);
        WordFormSession saved = captureSession();
        assertThat(saved.getMode()).isEqualTo(WordFormMode.MISTAKE);
        assertThat(saved.getCategory()).isEqualTo(WordFormCategory.NOUN_PLURAL);
        List<WordFormSessionItem> rows = captureSessionItems();
        assertThat(rows).extracting(WordFormSessionItem::getItemId).containsExactly(1L);
    }

    @Test
    void mixedModeCoversMultipleCategories() {
        when(itemRepository.findByDeletedOrderByIdAsc(0)).thenReturn(List.of(
                item(1L, WordFormCategory.NOUN_PLURAL, 1, "city", "cities", List.of()),
                item(2L, WordFormCategory.VERB_PAST, 1, "go", "went", List.of()),
                item(3L, WordFormCategory.ADJ_COMPARATIVE, 1, "big", "bigger", List.of())));
        when(progressRepository.findByUserId(1L)).thenReturn(List.of());
        stubSessionSave();
        stubSessionItemSaveAll();

        WordFormDtos.StartResponse response = service.start(1L,
                new WordFormDtos.StartRequest("MIXED", null, null, 3));

        assertThat(response.totalQuestions()).isEqualTo(3);
        List<WordFormSessionItem> rows = captureSessionItems();
        assertThat(rows).extracting(WordFormSessionItem::getItemId)
                .containsExactlyInAnyOrder(1L, 2L, 3L);
    }

    @Test
    void answeringTheSameItemTwiceDoesNotCountTwice() {
        WordFormItem item = item(1L, WordFormCategory.NOUN_PLURAL, 1, "city", "cities", List.of());
        WordFormSession session = session(10L, WordFormMode.CATEGORY, WordFormCategory.NOUN_PLURAL);
        session.setAnsweredCount(1);
        session.setCorrectCount(1);
        WordFormSessionItem row = row(20L, 10L, 1L, 0);
        row.setAnswer("cities");
        row.setCorrect(true);
        row.setAnsweredAt(Instant.now());
        when(sessionRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(session));
        when(sessionItemRepository.findBySessionIdAndItemId(10L, 1L)).thenReturn(Optional.of(row));
        when(itemRepository.findById(1L)).thenReturn(Optional.of(item));

        WordFormDtos.AnswerResponse response = service.answer(1L, 10L,
                new WordFormDtos.AnswerRequest(1L, "wrong"));

        assertThat(response.correct()).isTrue();
        assertThat(response.answeredCount()).isEqualTo(1);
        assertThat(response.correctCount()).isEqualTo(1);
        verify(progressRepository, never()).save(any());
    }

    @Test
    void detailHidesAnswersForUnansweredItems() {
        WordFormItem first = item(1L, WordFormCategory.NOUN_PLURAL, 1, "city", "cities", List.of());
        WordFormItem second = countabilityItem(2L, "information", "不可数名词",
                List.of("可数名词", "不可数名词"));
        WordFormSession session = session(10L, WordFormMode.CATEGORY, WordFormCategory.NOUN_PLURAL);
        session.setTotalQuestions(2);
        session.setAnsweredCount(1);
        session.setCorrectCount(1);
        WordFormSessionItem answered = row(20L, 10L, 1L, 0);
        answered.setAnswer("cities");
        answered.setCorrect(true);
        answered.setAnsweredAt(Instant.now());
        WordFormSessionItem unanswered = row(21L, 10L, 2L, 1);
        when(sessionRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(session));
        when(sessionItemRepository.findBySessionIdOrderByPositionAsc(10L))
                .thenReturn(List.of(answered, unanswered));
        when(itemRepository.findAllById(any())).thenReturn(List.of(first, second));

        WordFormDtos.SessionDetail detail = service.detail(1L, 10L);

        assertThat(detail.questions()).hasSize(2);
        assertThat(detail.questions().get(0).correctAnswer()).isEqualTo("cities");
        assertThat(detail.questions().get(0).explanation()).isEqualTo("rule");
        assertThat(detail.questions().get(1).correctAnswer()).isNull();
        assertThat(detail.questions().get(1).explanation()).isNull();
        assertThat(detail.questions().get(1).options())
                .containsExactly("可数名词", "不可数名词");
    }

    @Test
    void finishComputesPercentAndCategoryTotals() {
        WordFormItem plural = item(1L, WordFormCategory.NOUN_PLURAL, 1, "city", "cities", List.of());
        WordFormItem past = item(2L, WordFormCategory.VERB_PAST, 1, "go", "went", List.of());
        WordFormSession session = session(10L, WordFormMode.MIXED, null);
        session.setTotalQuestions(2);
        session.setAnsweredCount(2);
        session.setCorrectCount(1);
        WordFormSessionItem first = row(20L, 10L, 1L, 0);
        first.setAnswer("cities");
        first.setCorrect(true);
        first.setAnsweredAt(Instant.now());
        WordFormSessionItem second = row(21L, 10L, 2L, 1);
        second.setAnswer("goed");
        second.setCorrect(false);
        second.setAnsweredAt(Instant.now());
        when(sessionRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(session));
        when(sessionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(sessionItemRepository.findBySessionIdOrderByPositionAsc(10L))
                .thenReturn(List.of(first, second));
        when(itemRepository.findAllById(any())).thenReturn(List.of(plural, past));

        WordFormDtos.SessionResult result = service.finish(1L, 10L);

        assertThat(result.percent()).isEqualTo(50);
        assertThat(result.correctCount()).isEqualTo(1);
        assertThat(result.results()).hasSize(2);
        assertThat(result.results().get(1).yourAnswer()).isEqualTo("goed");
        assertThat(result.results().get(1).correctAnswer()).isEqualTo("went");
        assertThat(result.byCategory()).hasSize(2);
        assertThat(result.byCategory()).anySatisfy(category -> {
            assertThat(category.category()).isEqualTo("NOUN_PLURAL");
            assertThat(category.correct()).isEqualTo(1);
        });
        assertThat(result.durationSeconds()).isGreaterThanOrEqualTo(100);
    }

    @Test
    void anEmptyPoolIsRejected() {
        when(itemRepository.findByDeletedOrderByIdAsc(0)).thenReturn(List.of());
        when(progressRepository.findByUserId(1L)).thenReturn(List.of());

        assertThatThrownBy(() -> service.start(1L,
                new WordFormDtos.StartRequest("CATEGORY", "NOUN_PLURAL", null, 10)))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    private void stubAnswerLookups(WordFormSession session, WordFormSessionItem row,
                                   WordFormItem item) {
        when(sessionRepository.findByIdAndUserId(session.getId(), 1L)).thenReturn(Optional.of(session));
        when(sessionItemRepository.findBySessionIdAndItemId(session.getId(), item.getId()))
                .thenReturn(Optional.of(row));
        when(itemRepository.findById(item.getId())).thenReturn(Optional.of(item));
        when(progressRepository.findByUserIdAndItemId(1L, item.getId())).thenReturn(Optional.empty());
        when(sessionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(progressRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void stubSessionSave() {
        when(sessionRepository.save(any(WordFormSession.class))).thenAnswer(invocation -> {
            WordFormSession saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(50L);
            }
            return saved;
        });
    }

    private void stubSessionItemSaveAll() {
        when(sessionItemRepository.saveAll(any())).thenAnswer(invocation -> {
            Iterable<WordFormSessionItem> values = invocation.getArgument(0);
            List<WordFormSessionItem> copy = new ArrayList<>();
            values.forEach(copy::add);
            return copy;
        });
    }

    private WordFormSession captureSession() {
        ArgumentCaptor<WordFormSession> captor = ArgumentCaptor.forClass(WordFormSession.class);
        verify(sessionRepository).save(captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private List<WordFormSessionItem> captureSessionItems() {
        ArgumentCaptor<Iterable<WordFormSessionItem>> captor =
                ArgumentCaptor.forClass(Iterable.class);
        verify(sessionItemRepository).saveAll(captor.capture());
        List<WordFormSessionItem> rows = new ArrayList<>();
        captor.getValue().forEach(rows::add);
        return rows;
    }

    private WordFormProgress captureProgress() {
        ArgumentCaptor<WordFormProgress> captor = ArgumentCaptor.forClass(WordFormProgress.class);
        verify(progressRepository).save(captor.capture());
        return captor.getValue();
    }

    private WordFormProgress progress(Long itemId, boolean everWrong, int streak) {
        WordFormProgress progress = new WordFormProgress();
        progress.setUserId(1L);
        progress.setItemId(itemId);
        progress.setAttempts(1);
        progress.setCorrectCount(0);
        progress.setConsecutiveCorrect(streak);
        progress.setEverWrong(everWrong);
        return progress;
    }

    private WordFormSession session(Long id, WordFormMode mode, WordFormCategory category) {
        WordFormSession session = new WordFormSession();
        session.setId(id);
        session.setUserId(1L);
        session.setMode(mode);
        session.setCategory(category);
        session.setTotalQuestions(2);
        session.setCreatedAt(Instant.now().minusSeconds(120));
        return session;
    }

    private WordFormSessionItem row(Long id, Long sessionId, Long itemId, int position) {
        WordFormSessionItem row = new WordFormSessionItem();
        row.setId(id);
        row.setSessionId(sessionId);
        row.setItemId(itemId);
        row.setPosition(position);
        return row;
    }

    private WordFormItem item(Long id, WordFormCategory category, int level, String lemma,
                              String answer, List<String> accepted) {
        WordFormItem item = new WordFormItem();
        item.setId(id);
        item.setItemKey(category.name() + ":test:" + lemma);
        item.setCategory(category);
        item.setLevel(level);
        item.setLemma(lemma);
        item.setPrompt(category.prompt(lemma, null, null));
        item.setOptionsJson("[]");
        item.setAnswer(answer);
        item.setAcceptedJson(writeJson(accepted.isEmpty() ? List.of(answer) : accepted));
        item.setExplanation("rule");
        item.setExampleEn("example");
        item.setSortOrder(10);
        return item;
    }

    private WordFormItem countabilityItem(Long id, String lemma, String answer, List<String> options) {
        WordFormItem item = item(id, WordFormCategory.NOUN_COUNTABILITY, 1, lemma, answer, List.of());
        item.setOptionsJson(writeJson(options));
        return item;
    }

    private String writeJson(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
