package com.techenglish.exam;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExamAttemptSnapshotServiceTest {

    private static final long PAPER_ID = 10L;
    private static final long ATTEMPT_ID = 100L;

    private final ExamAttemptRepository attemptRepository = mock(ExamAttemptRepository.class);
    private final ExamAttemptQuestionRepository attemptQuestionRepository =
            mock(ExamAttemptQuestionRepository.class);
    private final ExamPaperQuestionRepository linkRepository = mock(ExamPaperQuestionRepository.class);
    private final QuestionRepository questionRepository = mock(QuestionRepository.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ExamAttemptSnapshotService service = new ExamAttemptSnapshotService(
            attemptRepository, attemptQuestionRepository, linkRepository, questionRepository, objectMapper);

    @Test
    void freezesOldSubmittedAttemptsBeforeTheLiveQuestionChanges() throws Exception {
        ExamAttempt attempt = attempt();
        ExamAttemptQuestion row = new ExamAttemptQuestion();
        row.setAttemptId(ATTEMPT_ID);
        row.setQuestionId(1L);
        row.setMaxScore(new BigDecimal("2"));
        Question live = question();
        when(attemptRepository.findByExamPaperIdAndDeleted(PAPER_ID, 0)).thenReturn(List.of(attempt));
        when(attemptQuestionRepository.findByAttemptIdAndDeletedOrderByIdAsc(ATTEMPT_ID, 0))
                .thenReturn(List.of(row));
        when(questionRepository.findAllById(any())).thenReturn(List.of(live));

        service.freezeExistingAttempts(PAPER_ID);

        assertThat(attempt.getQuestionSnapshotJson()).contains("Original prompt");
        List<ExamQuestionSnapshot> snapshots = service.read(attempt);
        assertThat(snapshots).singleElement().satisfies(snapshot -> {
            assertThat(snapshot.answer()).isEqualTo("a");
            assertThat(snapshot.maxScore()).isEqualByComparingTo("2");
        });
        verify(attemptRepository).save(attempt);
    }

    @Test
    void freezesInProgressAttemptsFromTheCurrentPaper() throws Exception {
        ExamAttempt attempt = attempt();
        ExamPaperQuestion link = new ExamPaperQuestion();
        link.setExamPaperId(PAPER_ID);
        link.setQuestionId(1L);
        link.setScore(new BigDecimal("3"));
        when(attemptRepository.findByExamPaperIdAndDeleted(PAPER_ID, 0)).thenReturn(List.of(attempt));
        when(attemptQuestionRepository.findByAttemptIdAndDeletedOrderByIdAsc(ATTEMPT_ID, 0))
                .thenReturn(List.of());
        when(linkRepository.findByExamPaperIdAndDeletedOrderBySortOrderAsc(PAPER_ID, 0))
                .thenReturn(List.of(link));
        when(questionRepository.findAllById(any())).thenReturn(List.of(question()));

        service.freezeExistingAttempts(PAPER_ID);

        assertThat(service.read(attempt)).singleElement()
                .extracting(ExamQuestionSnapshot::maxScore)
                .satisfies(score -> assertThat(score).isEqualByComparingTo("3"));
    }

    private ExamAttempt attempt() {
        ExamAttempt attempt = new ExamAttempt();
        attempt.setId(ATTEMPT_ID);
        attempt.setExamPaperId(PAPER_ID);
        attempt.setStatus(ExamAttempt.STATUS_IN_PROGRESS);
        return attempt;
    }

    private Question question() {
        Question question = new Question();
        question.setId(1L);
        question.setQuestionKey("exam-q1");
        question.setDomain(Question.DOMAIN_EXAM);
        question.setType("MCQ");
        question.setPrompt("Original prompt");
        question.setOptionsJson("[\"a\",\"b\"]");
        question.setAnswer("a");
        question.setSource("IMPORT");
        return question;
    }
}
