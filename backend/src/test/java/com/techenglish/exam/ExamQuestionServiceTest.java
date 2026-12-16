package com.techenglish.exam;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExamQuestionServiceTest {

    private static final long USER_ID = 1L;
    private static final long PAPER_ID = 10L;
    private static final long QUESTION_ID = 55L;

    private final ExamPaperService paperService = mock(ExamPaperService.class);
    private final ExamPaperQuestionRepository linkRepository = mock(ExamPaperQuestionRepository.class);
    private final QuestionRepository questionRepository = mock(QuestionRepository.class);
    private final ExamAttemptSnapshotService snapshotService = mock(ExamAttemptSnapshotService.class);
    private final ExamQuestionService service = new ExamQuestionService(
            paperService, linkRepository, questionRepository, snapshotService, new ObjectMapper());

    private ExamPaper paper;

    @BeforeEach
    void setUp() {
        paper = new ExamPaper();
        paper.setId(PAPER_ID);
        paper.setUserId(USER_ID);
        paper.setName("Unit test");
        paper.setTag("UNIT");
        paper.setDurationMinutes(60);
        paper.setTotalScore(new BigDecimal("2"));
        when(paperService.requirePaper(USER_ID, PAPER_ID)).thenReturn(paper);
        when(paperService.detail(USER_ID, PAPER_ID)).thenReturn(new ExamApiDtos.PaperDetail(
                PAPER_ID, "Unit test", "UNIT", "单元测试", null, null, 60, new BigDecimal("3"),
                Instant.now(), List.of(), List.of()));
    }

    @Test
    void updateMutatesTheSameQuestionAndLinkInPlace() {
        Question saved = question();
        ExamPaperQuestion link = link(2);
        when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.of(saved));
        when(linkRepository.findByExamPaperIdAndQuestionIdAndDeleted(PAPER_ID, QUESTION_ID, 0))
                .thenReturn(Optional.of(link));
        when(linkRepository.findByExamPaperIdAndDeleted(PAPER_ID, 0)).thenReturn(List.of(link));

        ExamApiDtos.PaperDetail detail = service.update(USER_ID, PAPER_ID, QUESTION_ID,
                new ExamApiDtos.QuestionUpdateRequest(
                        "MCQ", "Corrected prompt",
                        List.of("one", "two", "three", "four"), "three", "Corrected explanation",
                        new BigDecimal("3"), "", List.of()));

        assertThat(detail).isNotNull();
        assertThat(saved.getId()).isEqualTo(QUESTION_ID);
        assertThat(saved.getQuestionKey()).isEqualTo("exam-fixed-key");
        assertThat(saved.getPrompt()).isEqualTo("Corrected prompt");
        assertThat(saved.getAnswer()).isEqualTo("three");
        assertThat(saved.getExplanation()).isEqualTo("Corrected explanation");
        assertThat(saved.getType()).isEqualTo("MCQ");
        assertThat(link.getScore()).isEqualByComparingTo("3");
        assertThat(link.getSortOrder()).isEqualTo(2);
        verify(snapshotService).freezeExistingAttempts(PAPER_ID);
        verify(questionRepository).save(saved);
        verify(paperService).recomputeTotal(paper, List.of(link));
    }

    @Test
    void savedQuestionTypeCannotChangeDuringEdit() {
        when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.of(question()));
        when(linkRepository.findByExamPaperIdAndQuestionIdAndDeleted(PAPER_ID, QUESTION_ID, 0))
                .thenReturn(Optional.of(link(2)));

        ApiException ex = catchThrowableOfType(() -> service.update(USER_ID, PAPER_ID, QUESTION_ID,
                new ExamApiDtos.QuestionUpdateRequest(
                        "TRUE_FALSE", "prompt", List.of(), "TRUE", "", new BigDecimal("2"),
                        "", List.of())), ApiException.class);

        assertThat(ex.getCode()).isEqualTo("EXAM_TYPE_IMMUTABLE");
        verify(snapshotService, never()).freezeExistingAttempts(PAPER_ID);
        verify(questionRepository, never()).save(any());
    }

    @Test
    void addingOneQuestionAppendsAfterTheCurrentMaximumOrder() {
        ExamPaperQuestion existing = link(7);
        when(linkRepository.findByExamPaperIdAndDeleted(PAPER_ID, 0)).thenReturn(List.of(existing));
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> {
            Question created = inv.getArgument(0);
            created.setId(99L);
            return created;
        });
        when(linkRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));

        ExamApiDtos.SaveResponse response = service.saveQuestions(USER_ID, PAPER_ID,
                new ExamApiDtos.SaveQuestionsRequest(List.of(new ExamApiDtos.DraftItem(
                        null, "MCQ", "New question", List.of("a", "b", "c", "d"), "a", "",
                        new BigDecimal("2"), List.of(), "", List.of()))));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ExamPaperQuestion>> links = ArgumentCaptor.forClass(List.class);
        verify(linkRepository).saveAll(links.capture());
        assertThat(response.added()).isEqualTo(1);
        assertThat(links.getValue()).singleElement().satisfies(link -> {
            assertThat(link.getQuestionId()).isEqualTo(99L);
            assertThat(link.getSortOrder()).isEqualTo(8);
            assertThat(link.getScore()).isEqualByComparingTo("2");
        });
        verify(snapshotService).freezeExistingAttempts(PAPER_ID);
    }

    private Question question() {
        Question question = new Question();
        question.setId(QUESTION_ID);
        question.setQuestionKey("exam-fixed-key");
        question.setDomain(Question.DOMAIN_EXAM);
        question.setType("MCQ");
        question.setPrompt("Old prompt");
        question.setOptionsJson("[\"a\",\"b\",\"c\",\"d\"]");
        question.setAnswer("a");
        question.setExplanation("Old explanation");
        question.setSource("IMPORT");
        return question;
    }

    private ExamPaperQuestion link(int sortOrder) {
        ExamPaperQuestion link = new ExamPaperQuestion();
        link.setExamPaperId(PAPER_ID);
        link.setQuestionId(QUESTION_ID);
        link.setScore(new BigDecimal("2"));
        link.setSortOrder(sortOrder);
        return link;
    }
}
