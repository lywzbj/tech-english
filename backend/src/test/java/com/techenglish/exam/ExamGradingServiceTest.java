package com.techenglish.exam;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.ai.AiGateway;
import com.techenglish.ai.ExamDtos;
import com.techenglish.common.ApiException;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionAttemptRepository;
import com.techenglish.question.QuestionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Grading contract: objective items are scored locally against the bank answer
 * (never sent to the AI), writing items are scored by the model on their own
 * 0..maxScore scale, and a submission past the grace window is refused.
 */
class ExamGradingServiceTest {

    private static final long USER_ID = 1L;
    private static final long PAPER_ID = 10L;
    private static final long ATTEMPT_ID = 100L;

    private final ExamAttemptRepository attemptRepository = mock(ExamAttemptRepository.class);
    private final ExamAttemptQuestionRepository attemptQuestionRepository =
            mock(ExamAttemptQuestionRepository.class);
    private final ExamPaperRepository paperRepository = mock(ExamPaperRepository.class);
    private final ExamPaperQuestionRepository linkRepository = mock(ExamPaperQuestionRepository.class);
    private final QuestionRepository questionRepository = mock(QuestionRepository.class);
    private final QuestionAttemptRepository questionAttemptRepository = mock(QuestionAttemptRepository.class);
    private final AiGateway aiGateway = mock(AiGateway.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final TransactionTemplate transactionTemplate = passThroughTransactions();
    private final ExamAttemptSnapshotService snapshotService = new ExamAttemptSnapshotService(
            attemptRepository, attemptQuestionRepository, linkRepository, questionRepository, objectMapper);

    private final ExamGradingService service = new ExamGradingService(attemptRepository,
            attemptQuestionRepository, paperRepository, snapshotService, questionRepository,
            questionAttemptRepository, aiGateway, objectMapper, transactionTemplate);

    @SuppressWarnings("unchecked")
    private static TransactionTemplate passThroughTransactions() {
        TransactionTemplate template = mock(TransactionTemplate.class);
        when(template.execute(any())).thenAnswer(invocation ->
                ((TransactionCallback<Object>) invocation.getArgument(0)).doInTransaction(null));
        return template;
    }

    @Test
    void objectiveItemsScoreLocallyAndNeverReachTheAi() {
        Question mcq = bankQuestion(1L, "exam-m1", "MCQ", "Pick the past tense: The service ___ down.",
                "[\"went\",\"goes\"]", "went");
        Question tf = bankQuestion(2L, "exam-m2", "TRUE_FALSE", "404 means server error.",
                "[\"TRUE\",\"FALSE\"]", "FALSE");
        Question fill = bankQuestion(3L, "exam-m3", "FILL_BLANK", "The doc ___ (publish) last week.",
                "[]", "was published~published");
        stubPaperWith(mcq, tf, fill);
        stubAttempt(30, 60);

        ExamApiDtos.SubmitResponse response = service.submit(USER_ID, ATTEMPT_ID,
                new ExamApiDtos.SubmitRequest(List.of(
                        new ExamApiDtos.AnswerItem(1L, " Went "),
                        new ExamApiDtos.AnswerItem(2L, "false"),
                        new ExamApiDtos.AnswerItem(3L, "published"))));

        verify(aiGateway, never()).gradeExamAnswers(anyLong(), anyMap());
        Map<Long, ExamApiDtos.ResultItem> byQuestion = response.results().stream()
                .collect(Collectors.toMap(ExamApiDtos.ResultItem::questionId, Function.identity()));
        assertThat(byQuestion.get(1L).correct()).isTrue();
        assertThat(byQuestion.get(1L).score()).isEqualByComparingTo("2");
        assertThat(byQuestion.get(2L).correct()).isTrue();
        assertThat(byQuestion.get(3L).correct()).isTrue(); // ~-separated variant accepted
        assertThat(response.score()).isEqualByComparingTo("5");
        assertThat(response.status()).isEqualTo(ExamAttempt.STATUS_SUBMITTED);
    }

    @Test
    void writingItemsAreScoredByTheAiOnTheirOwnScale() {
        Question mcq = bankQuestion(1L, "exam-m1", "MCQ", "Question?", "[\"a\",\"b\"]", "a");
        Question essay = bankQuestion(2L, "exam-e1", "WRITING", "Write about caching.", "[]", "model essay");
        stubPaperWith(mcq, essay);
        stubAttempt(10, 60);
        when(aiGateway.gradeExamAnswers(anyLong(), anyMap())).thenReturn(new ExamDtos.ExamGradePayload(
                List.of(new ExamDtos.ExamGradeVerdict(0, 3.5, "结构清晰，细节到位。"))));

        ExamApiDtos.SubmitResponse response = service.submit(USER_ID, ATTEMPT_ID,
                new ExamApiDtos.SubmitRequest(List.of(
                        new ExamApiDtos.AnswerItem(1L, "a"),
                        new ExamApiDtos.AnswerItem(2L, "my own essay"))));

        ExamApiDtos.ResultItem writing = response.results().stream()
                .filter(item -> item.questionId() == 2L).findFirst().orElseThrow();
        assertThat(writing.score()).isEqualByComparingTo("3.5");
        assertThat(writing.maxScore()).isEqualByComparingTo("4");
        assertThat(writing.judgedBy()).isEqualTo(ExamAttemptQuestion.JUDGED_BY_AI);
        assertThat(writing.correct()).isTrue(); // 3.5 >= 0.6 * 4
        assertThat(writing.feedback()).contains("结构清晰");
        assertThat(response.score()).isEqualByComparingTo("5.5");
    }

    @Test
    void missingAiVerdictDegradesToZeroWithExplicitNote() {
        Question essay = bankQuestion(1L, "exam-e1", "WRITING", "Write.", "[]", "model");
        stubPaperWith(essay);
        stubAttempt(1, 60);
        when(aiGateway.gradeExamAnswers(anyLong(), anyMap()))
                .thenReturn(new ExamDtos.ExamGradePayload(List.of()));

        ExamApiDtos.SubmitResponse response = service.submit(USER_ID, ATTEMPT_ID,
                new ExamApiDtos.SubmitRequest(List.of(new ExamApiDtos.AnswerItem(1L, "my essay"))));

        ExamApiDtos.ResultItem item = response.results().get(0);
        assertThat(item.score()).isEqualByComparingTo("0");
        assertThat(item.correct()).isNull();
        assertThat(item.feedback()).contains("AI 未返回");
    }

    @Test
    void blankWritingScoresZeroWithoutAnAiCall() {
        Question essay = bankQuestion(1L, "exam-e1", "WRITING", "Write.", "[]", "model");
        stubPaperWith(essay);
        stubAttempt(1, 60);

        ExamApiDtos.SubmitResponse response = service.submit(USER_ID, ATTEMPT_ID,
                new ExamApiDtos.SubmitRequest(List.of(new ExamApiDtos.AnswerItem(1L, "   "))));

        verify(aiGateway, never()).gradeExamAnswers(anyLong(), anyMap());
        assertThat(response.results().get(0).score()).isEqualByComparingTo("0");
    }

    @Test
    void skippedQuestionsScoreZeroAndCountAsWrongEvenIfAnAnswerIsSent() {
        Question mcq = bankQuestion(1L, "exam-m1", "MCQ", "Question?", "[\"a\",\"b\"]", "a");
        Question essay = bankQuestion(2L, "exam-e1", "WRITING", "Write.", "[]", "model");
        Question cloze = compositeQuestion(3L, "exam-c1", "CLOZE", "Passage ...",
                """
                [{"stem":"41","options":["when","that"],"answer":"when","explanation":"","score":1}]
                """);
        stubPaperWith(mcq, essay, cloze);
        stubAttempt(10, 60);

        ExamApiDtos.SubmitResponse response = service.submit(USER_ID, ATTEMPT_ID,
                new ExamApiDtos.SubmitRequest(List.of(
                        new ExamApiDtos.AnswerItem(1L, "a", true),
                        new ExamApiDtos.AnswerItem(2L, "my essay", true),
                        new ExamApiDtos.AnswerItem(3L, "[\"when\"]", true))));

        verify(aiGateway, never()).gradeExamAnswers(anyLong(), anyMap());
        ExamApiDtos.ResultItem mcqResult = response.results().get(0);
        assertThat(mcqResult.yourAnswer()).isEmpty();
        assertThat(mcqResult.correct()).isFalse();
        assertThat(mcqResult.score()).isEqualByComparingTo("0");
        assertThat(mcqResult.feedback()).contains("不会做");

        ExamApiDtos.ResultItem essayResult = response.results().get(1);
        assertThat(essayResult.yourAnswer()).isEmpty();
        assertThat(essayResult.correct()).isFalse();
        assertThat(essayResult.score()).isEqualByComparingTo("0");
        assertThat(essayResult.feedback()).contains("不会做");

        ExamApiDtos.ResultItem clozeResult = response.results().get(2);
        assertThat(clozeResult.correct()).isFalse();
        assertThat(clozeResult.score()).isEqualByComparingTo("0");
        assertThat(clozeResult.subResults()).singleElement().satisfies(sub -> {
            assertThat(sub.correct()).isFalse();
            assertThat(sub.yourAnswer()).isEmpty();
        });
        assertThat(response.score()).isEqualByComparingTo("0");
    }

    @Test
    void compositeItemGradesEachSubQuestionWithPartialCredit() {
        // 完形:小题1选择型答错、小题2填空(~变体)答对 → 0 + 2 分。
        Question cloze = compositeQuestion(1L, "exam-c1", "CLOZE", "There was a time ___41___ ...",
                """
                [{"stem":"41","options":["when","that"],"answer":"when","explanation":"定语从句","score":1},
                 {"stem":"42","options":[],"answer":"arrived~had arrived","explanation":"时态","score":2}]""");
        // 阅读:两个选择型小题全对 → 2 + 2 分。
        Question reading = compositeQuestion(2L, "exam-c2", "READING", "The museum opens at 9:00 ...",
                """
                [{"stem":"Q1","options":["every day","Mondays"],"answer":"every day","explanation":"","score":2},
                 {"stem":"Q2","options":["Yes","No"],"answer":"Yes","explanation":"","score":2}]""");
        stubPaperWith(cloze, reading);
        stubAttempt(30, 60);

        ExamApiDtos.SubmitResponse response = service.submit(USER_ID, ATTEMPT_ID,
                new ExamApiDtos.SubmitRequest(List.of(
                        new ExamApiDtos.AnswerItem(1L, "[\"that\",\"had arrived\"]"),
                        new ExamApiDtos.AnswerItem(2L, "[\"every day\",\"yes\"]"))));

        verify(aiGateway, never()).gradeExamAnswers(anyLong(), anyMap());
        Map<Long, ExamApiDtos.ResultItem> byQuestion = response.results().stream()
                .collect(Collectors.toMap(ExamApiDtos.ResultItem::questionId, Function.identity()));

        ExamApiDtos.ResultItem clozeResult = byQuestion.get(1L);
        assertThat(clozeResult.subResults()).hasSize(2);
        assertThat(clozeResult.subResults().get(0).correct()).isFalse();
        assertThat(clozeResult.subResults().get(0).score()).isEqualByComparingTo("0");
        assertThat(clozeResult.subResults().get(0).correctAnswer()).isEqualTo("when");
        assertThat(clozeResult.subResults().get(1).correct()).isTrue();
        assertThat(clozeResult.subResults().get(1).score()).isEqualByComparingTo("2");
        assertThat(clozeResult.score()).isEqualByComparingTo("2");
        assertThat(clozeResult.correct()).isFalse(); // 未全对
        assertThat(clozeResult.feedback()).contains("答对 1/2");
        assertThat(clozeResult.material()).startsWith("There was a time");

        ExamApiDtos.ResultItem readingResult = byQuestion.get(2L);
        assertThat(readingResult.subResults()).hasSize(2);
        assertThat(readingResult.subResults().get(1).correct()).isTrue(); // 忽略大小写
        assertThat(readingResult.score()).isEqualByComparingTo("4");
        assertThat(readingResult.correct()).isTrue();
        assertThat(response.score()).isEqualByComparingTo("6");

        // 历史回看:从 exam_attempt_question 的 answer + feedback 明细重建逐小题结果。
        var captor = org.mockito.ArgumentCaptor.forClass(ExamAttemptQuestion.class);
        verify(attemptQuestionRepository, org.mockito.Mockito.times(2)).save(captor.capture());
        when(attemptQuestionRepository.findByAttemptIdAndDeletedOrderByIdAsc(ATTEMPT_ID, 0))
                .thenReturn(captor.getAllValues());

        ExamApiDtos.SubmitResponse replay = service.attemptDetail(USER_ID, ATTEMPT_ID);
        ExamApiDtos.ResultItem replayed = replay.results().stream()
                .filter(item -> item.questionId() == 1L).findFirst().orElseThrow();
        assertThat(replayed.subResults()).hasSize(2);
        assertThat(replayed.subResults().get(0).yourAnswer()).isEqualTo("that");
        assertThat(replayed.subResults().get(0).correct()).isFalse();
        assertThat(replayed.subResults().get(1).yourAnswer()).isEqualTo("had arrived");
        assertThat(replayed.subResults().get(1).correct()).isTrue();
        assertThat(replayed.score()).isEqualByComparingTo("2");
    }

    @Test
    void dialogueAndWordFormGradeLocallyAgainstTheirBanks() {
        Question dialogue = compositeQuestion(1L, "exam-d1", "DIALOGUE", "A: ___1___\nB: I'm fine.",
                """
                [{"stem":"1","answerMode":"BANK_CHOICE","options":[],"answer":"How are you?","explanation":"问候","score":1}]""");
        dialogue.setWordBankJson("""
                ["How are you?","Where are you going?"]""");
        Question wordForm = compositeQuestion(2L, "exam-w1", "WORD_FORM", "She is the ___1___ student.",
                """
                [{"stem":"1","answerMode":"FILL","options":[],"answer":"best~the best","explanation":"最高级","score":2}]""");
        wordForm.setWordBankJson("""
                ["good","care"]""");
        stubPaperWith(dialogue, wordForm);
        stubAttempt(30, 60);

        ExamApiDtos.SubmitResponse response = service.submit(USER_ID, ATTEMPT_ID,
                new ExamApiDtos.SubmitRequest(List.of(
                        new ExamApiDtos.AnswerItem(1L, "[\"How are you?\"]"),
                        new ExamApiDtos.AnswerItem(2L, "[\"the best\"]"))));

        verify(aiGateway, never()).gradeExamAnswers(anyLong(), anyMap());
        assertThat(response.results().get(0).subResults().get(0).answerMode()).isEqualTo("BANK_CHOICE");
        assertThat(response.results().get(0).score()).isEqualByComparingTo("1");
        assertThat(response.results().get(1).subResults().get(0).answerMode()).isEqualTo("FILL");
        assertThat(response.results().get(1).correct()).isTrue();
        assertThat(response.results().get(1).score()).isEqualByComparingTo("2");
        assertThat(response.results().get(1).wordBank()).containsExactly("good", "care");
        assertThat(response.score()).isEqualByComparingTo("3");
    }

    @Test
    void readingOpenSubquestionIsGradedByAiWithContextAndHistorySurvives() {
        Question reading = compositeQuestion(1L, "exam-r1", "READING", "The museum opens at 9:00.",
                """
                [{"stem":"Q1","answerMode":"CHOICE","options":["9:00","10:00"],"answer":"9:00","explanation":"","score":2},
                 {"stem":"When does the museum open?","answerMode":"OPEN","options":[],"answer":"It opens at 9:00.","explanation":"细节题","score":2}]""");
        stubPaperWith(reading);
        stubAttempt(30, 60);
        var payloadCaptor = org.mockito.ArgumentCaptor.forClass(Map.class);
        when(aiGateway.gradeExamAnswers(anyLong(), payloadCaptor.capture()))
                .thenReturn(new ExamDtos.ExamGradePayload(
                        List.of(new ExamDtos.ExamGradeVerdict(0, 2.0, "句子完整，信息准确。"))));

        ExamApiDtos.SubmitResponse response = service.submit(USER_ID, ATTEMPT_ID,
                new ExamApiDtos.SubmitRequest(List.of(
                        new ExamApiDtos.AnswerItem(1L, "[\"9:00\",\"It opens at nine.\"]"))));

        String itemsJson = String.valueOf(payloadCaptor.getValue().get("items"));
        assertThat(itemsJson).contains("SUBQUESTION", "The museum opens at 9:00.",
                "When does the museum open?", "It opens at 9:00.", "It opens at nine.");
        ExamApiDtos.ResultItem result = response.results().get(0);
        assertThat(result.subResults()).hasSize(2);
        assertThat(result.subResults().get(0).judgedBy()).isEqualTo(ExamAttemptQuestion.JUDGED_BY_RULE);
        assertThat(result.subResults().get(1).judgedBy()).isEqualTo(ExamAttemptQuestion.JUDGED_BY_AI);
        assertThat(result.subResults().get(1).feedback()).contains("句子完整");
        assertThat(result.score()).isEqualByComparingTo("4");
        assertThat(result.correct()).isTrue();
        assertThat(result.judgedBy()).isEqualTo(ExamAttemptQuestion.JUDGED_BY_AI);

        var rowCaptor = org.mockito.ArgumentCaptor.forClass(ExamAttemptQuestion.class);
        verify(attemptQuestionRepository).save(rowCaptor.capture());
        when(attemptQuestionRepository.findByAttemptIdAndDeletedOrderByIdAsc(ATTEMPT_ID, 0))
                .thenReturn(rowCaptor.getAllValues());
        ExamApiDtos.SubmitResponse replay = service.attemptDetail(USER_ID, ATTEMPT_ID);
        ExamApiDtos.SubResult replayed = replay.results().get(0).subResults().get(1);
        assertThat(replayed.answerMode()).isEqualTo("OPEN");
        assertThat(replayed.judgedBy()).isEqualTo(ExamAttemptQuestion.JUDGED_BY_AI);
        assertThat(replayed.feedback()).contains("句子完整");
        assertThat(replayed.score()).isEqualByComparingTo("2");
    }

    @Test
    void missingOpenSubVerdictOnlyZeroesThatSubquestion() {
        Question reading = compositeQuestion(1L, "exam-r1", "READING", "Passage.",
                """
                [{"stem":"Q1","answerMode":"CHOICE","options":["a","b"],"answer":"a","explanation":"","score":2},
                 {"stem":"Why?","answerMode":"OPEN","options":[],"answer":"Because ...","explanation":"","score":2}]""");
        stubPaperWith(reading);
        stubAttempt(30, 60);
        when(aiGateway.gradeExamAnswers(anyLong(), anyMap()))
                .thenReturn(new ExamDtos.ExamGradePayload(List.of()));

        ExamApiDtos.SubmitResponse response = service.submit(USER_ID, ATTEMPT_ID,
                new ExamApiDtos.SubmitRequest(List.of(
                        new ExamApiDtos.AnswerItem(1L, "[\"a\",\"My sentence.\"]"))));

        ExamApiDtos.ResultItem result = response.results().get(0);
        assertThat(result.subResults().get(0).score()).isEqualByComparingTo("2");
        assertThat(result.subResults().get(1).score()).isEqualByComparingTo("0");
        assertThat(result.subResults().get(1).feedback()).contains("AI 未返回");
        assertThat(result.score()).isEqualByComparingTo("2");
        assertThat(result.correct()).isFalse();
    }

    @Test
    void compositeWithBlankAnswerScoresEverySubQuestionZero() {
        Question cloze = compositeQuestion(1L, "exam-c1", "CLOZE", "Passage ...",
                """
                [{"stem":"41","options":["when","that"],"answer":"when","explanation":"","score":1},
                 {"stem":"42","options":["where","which"],"answer":"where","explanation":"","score":1}]""");
        stubPaperWith(cloze);
        stubAttempt(10, 60);

        ExamApiDtos.SubmitResponse response = service.submit(USER_ID, ATTEMPT_ID,
                new ExamApiDtos.SubmitRequest(List.of(
                        new ExamApiDtos.AnswerItem(1L, "   "),
                        new ExamApiDtos.AnswerItem(2L, "[\"when\",\"where\"]"))));

        verify(aiGateway, never()).gradeExamAnswers(anyLong(), anyMap());
        ExamApiDtos.ResultItem item = response.results().get(0);
        assertThat(item.score()).isEqualByComparingTo("0");
        assertThat(item.correct()).isFalse();
        assertThat(item.subResults()).hasSize(2);
        assertThat(item.subResults()).allMatch(sub -> !sub.correct());
    }

    @Test
    void submissionPastGraceWindowIsRefused() {
        Question mcq = bankQuestion(1L, "exam-m1", "MCQ", "Question?", "[\"a\",\"b\"]", "a");
        stubPaperWith(mcq);
        stubAttempt(0, 1);
        // duration 60s + grace 60s; started 150s ago -> clearly beyond the window.
        Instant longAgo = Instant.now().minus(150, ChronoUnit.SECONDS);
        attemptOf(longAgo);

        ApiException ex = catchThrowableOfType(
                () -> service.submit(USER_ID, ATTEMPT_ID,
                        new ExamApiDtos.SubmitRequest(List.of(new ExamApiDtos.AnswerItem(1L, "a")))),
                ApiException.class);
        assertThat(ex.getCode()).isEqualTo("EXAM_TIME_UP");
    }

    @Test
    void resubmittingAClosedAttemptConflicts() {
        ExamAttempt attempt = new ExamAttempt();
        attempt.setId(ATTEMPT_ID);
        attempt.setUserId(USER_ID);
        attempt.setExamPaperId(PAPER_ID);
        attempt.setStatus(ExamAttempt.STATUS_SUBMITTED);
        attempt.setStartedAt(Instant.now());
        when(attemptRepository.findByIdAndUserIdAndDeleted(ATTEMPT_ID, USER_ID, 0))
                .thenReturn(Optional.of(attempt));

        ApiException ex = catchThrowableOfType(
                () -> service.submit(USER_ID, ATTEMPT_ID,
                        new ExamApiDtos.SubmitRequest(List.of())),
                ApiException.class);
        assertThat(ex.getCode()).isEqualTo("EXAM_ALREADY_SUBMITTED");
    }

    @Test
    void practiceSubmissionIgnoresDeadlineAndReportsPracticeMode() {
        Question mcq = bankQuestion(1L, "exam-m1", "MCQ", "Question?", "[\"a\",\"b\"]", "a");
        stubPaperWith(mcq);
        stubAttempt(0, 1);
        attempt.setMode(ExamAttempt.MODE_PRACTICE);
        attempt.setQuestionSnapshotJson(null);
        attemptOf(Instant.now().minus(2, ChronoUnit.HOURS));

        ExamApiDtos.SubmitResponse response = service.submit(USER_ID, ATTEMPT_ID,
                new ExamApiDtos.SubmitRequest(List.of(new ExamApiDtos.AnswerItem(1L, "a"))));

        assertThat(response.mode()).isEqualTo(ExamAttempt.MODE_PRACTICE);
        assertThat(response.overtime()).isFalse();
        assertThat(response.elapsedSeconds()).isNull();
        assertThat(response.score()).isEqualByComparingTo("2");
        assertThat(attempt.getElapsedSeconds()).isNull();
        assertThat(attempt.getOvertime()).isZero();
        assertThat(attempt.getProgressJson()).isNull();
    }

    @Test
    void gradingUsesTheStartSnapshotAfterTheLiveQuestionIsEdited() throws Exception {
        stubAttempt(30, 60);
        attempt.setQuestionSnapshotJson(objectMapper.writeValueAsString(List.of(
                new ExamQuestionSnapshot(1L, "exam-old", "MCQ", "Old prompt: The service ___ down.",
                        List.of("went", "goes"), "went", "old explanation", null, List.of(),
                        new BigDecimal("2")))));
        // 原地修改后的当前试卷已经换了题干和答案，但本次作答仍按开考快照判分。
        Question edited = bankQuestion(1L, "exam-old", "MCQ", "New prompt: The service ___ down.",
                "[\"went\",\"goes\"]", "goes");
        stubPaperWith(edited);

        ExamApiDtos.SubmitResponse response = service.submit(USER_ID, ATTEMPT_ID,
                new ExamApiDtos.SubmitRequest(List.of(new ExamApiDtos.AnswerItem(1L, "went"))));

        ExamApiDtos.ResultItem result = response.results().get(0);
        assertThat(result.correct()).isTrue();
        assertThat(result.prompt()).isEqualTo("Old prompt: The service ___ down.");
        assertThat(result.correctAnswer()).isEqualTo("went");
    }

    /* ---- fixtures ---- */

    private ExamAttempt attempt;

    private void stubAttempt(int elapsedSecondsAgo, int durationMinutes) {
        attempt = new ExamAttempt();
        attempt.setId(ATTEMPT_ID);
        attempt.setUserId(USER_ID);
        attempt.setExamPaperId(PAPER_ID);
        attempt.setStatus(ExamAttempt.STATUS_IN_PROGRESS);
        attempt.setStartedAt(Instant.now().minus(elapsedSecondsAgo, ChronoUnit.SECONDS));
        attempt.setTotalScore(new BigDecimal("5"));
        when(attemptRepository.findByIdAndUserIdAndDeleted(ATTEMPT_ID, USER_ID, 0))
                .thenReturn(Optional.of(attempt));
        when(attemptRepository.save(any(ExamAttempt.class))).thenAnswer(inv -> inv.getArgument(0));

        ExamPaper paper = new ExamPaper();
        paper.setId(PAPER_ID);
        paper.setUserId(USER_ID);
        paper.setName("Unit test");
        paper.setTag("UNIT");
        paper.setDurationMinutes(durationMinutes);
        paper.setTotalScore(new BigDecimal("5"));
        when(paperRepository.findByIdAndUserIdAndDeleted(PAPER_ID, USER_ID, 0))
                .thenReturn(Optional.of(paper));
    }

    private void attemptOf(Instant startedAt) {
        attempt.setStartedAt(startedAt);
    }

    private void stubPaperWith(Question... questions) {
        List<ExamPaperQuestion> links = new java.util.ArrayList<>();
        for (int i = 0; i < questions.length; i++) {
            ExamPaperQuestion link = new ExamPaperQuestion();
            link.setExamPaperId(PAPER_ID);
            link.setQuestionId(questions[i].getId());
            link.setScore(switch (questions[i].getType()) {
                case "MCQ", "TRUE_FALSE" -> new BigDecimal("2");
                case "FILL_BLANK" -> BigDecimal.ONE;
                default -> new BigDecimal("4");
            });
            link.setSortOrder(i);
            links.add(link);
        }
        when(linkRepository.findByExamPaperIdAndDeletedOrderBySortOrderAsc(PAPER_ID, 0)).thenReturn(links);
        when(questionRepository.findAllById(any())).thenReturn(List.of(questions));
        when(attemptQuestionRepository.save(any(ExamAttemptQuestion.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(questionAttemptRepository.save(any(com.techenglish.question.QuestionAttempt.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private static Question compositeQuestion(Long id, String key, String type, String material,
                                               String subQuestionsJson) {
        Question question = bankQuestion(id, key, type, "阅读下面材料，完成小题。", "[]", "[]");
        question.setMaterial(material);
        question.setSubQuestionsJson(subQuestionsJson);
        return question;
    }

    private static Question bankQuestion(Long id, String key, String type, String prompt,
                                         String optionsJson, String answer) {
        Question question = new Question();
        question.setId(id);
        question.setQuestionKey(key);
        question.setDomain(Question.DOMAIN_EXAM);
        question.setType(type);
        question.setPrompt(prompt);
        question.setOptionsJson(optionsJson);
        question.setAnswer(answer);
        question.setExplanation("解析");
        question.setSource("IMPORT");
        return question;
    }
}
