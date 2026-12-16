package com.techenglish.exam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import com.techenglish.concept.ConceptNode;
import com.techenglish.concept.ConceptNodeRepository;
import com.techenglish.concept.ConceptNodeType;
import com.techenglish.question.QuestionRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExamPaperServiceTest {

    private static final long USER_ID = 1L;
    private static final long PAPER_ID = 10L;
    private static final long CONCEPT_ID = 7L;

    private final ExamPaperRepository paperRepository = mock(ExamPaperRepository.class);
    private final ExamPaperQuestionRepository linkRepository = mock(ExamPaperQuestionRepository.class);
    private final ExamAttemptRepository attemptRepository = mock(ExamAttemptRepository.class);
    private final QuestionRepository questionRepository = mock(QuestionRepository.class);
    private final ExamAttemptSnapshotService snapshotService = mock(ExamAttemptSnapshotService.class);
    private final ConceptNodeRepository conceptNodeRepository = mock(ConceptNodeRepository.class);
    private final ExamPaperService service = new ExamPaperService(
            paperRepository, linkRepository, attemptRepository, questionRepository,
            snapshotService, conceptNodeRepository, new ObjectMapper());

    @Test
    void createStoresTheSelectedKnowledgeNodeAndReturnsItsName() {
        when(conceptNodeRepository.findById(CONCEPT_ID)).thenReturn(Optional.of(concept()));
        when(paperRepository.save(any(ExamPaper.class))).thenAnswer(inv -> inv.getArgument(0));

        ExamApiDtos.PaperSummary summary = service.create(USER_ID, request(CONCEPT_ID));

        assertThat(summary.conceptNodeId()).isEqualTo(CONCEPT_ID);
        assertThat(summary.conceptName()).isEqualTo("一般现在时");
    }

    @Test
    void directoryNodesCannotBeLinkedAsASource() {
        ConceptNode directory = concept();
        directory.setNodeType(ConceptNodeType.DIRECTORY);
        when(conceptNodeRepository.findById(CONCEPT_ID)).thenReturn(Optional.of(directory));

        ApiException ex = catchThrowableOfType(
                () -> service.create(USER_ID, request(CONCEPT_ID)), ApiException.class);

        assertThat(ex.getCode()).isEqualTo("EXAM_CONCEPT_NOT_KNOWLEDGE");
        verify(paperRepository, never()).save(any());
    }

    @Test
    void updateCanClearTheConceptAssociation() {
        ExamPaper paper = paper();
        paper.setConceptNodeId(CONCEPT_ID);
        when(paperRepository.findByIdAndUserIdAndDeleted(PAPER_ID, USER_ID, 0))
                .thenReturn(Optional.of(paper));
        when(linkRepository.countByExamPaperIdAndDeleted(PAPER_ID, 0)).thenReturn(0L);
        when(attemptRepository
                .findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(PAPER_ID, USER_ID, 0))
                .thenReturn(List.of());

        ExamApiDtos.PaperSummary summary = service.update(USER_ID, PAPER_ID, request(null));

        assertThat(paper.getConceptNodeId()).isNull();
        assertThat(summary.conceptNodeId()).isNull();
        assertThat(summary.conceptName()).isNull();
    }

    @Test
    void listResolvesConceptNamesForTheDisplayColumn() {
        ExamPaper paper = paper();
        paper.setConceptNodeId(CONCEPT_ID);
        when(paperRepository.findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0))
                .thenReturn(List.of(paper));
        when(linkRepository.findByExamPaperIdInAndDeleted(anyCollection(), any()))
                .thenReturn(List.of());
        when(attemptRepository.findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0))
                .thenReturn(List.of());
        when(conceptNodeRepository.findAllById(anyIterable())).thenReturn(List.of(concept()));

        List<ExamApiDtos.PaperSummary> list = service.list(USER_ID);

        assertThat(list).singleElement().satisfies(summary -> {
            assertThat(summary.conceptNodeId()).isEqualTo(CONCEPT_ID);
            assertThat(summary.conceptName()).isEqualTo("一般现在时");
        });
    }

    @Test
    void listHandlesPapersWithoutAConceptAssociation() {
        ExamPaper paper = paper();
        when(paperRepository.findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0))
                .thenReturn(List.of(paper));
        when(linkRepository.findByExamPaperIdInAndDeleted(anyCollection(), any()))
                .thenReturn(List.of());
        when(attemptRepository.findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0))
                .thenReturn(List.of());

        List<ExamApiDtos.PaperSummary> list = service.list(USER_ID);

        assertThat(list).singleElement().satisfies(summary -> {
            assertThat(summary.conceptNodeId()).isNull();
            assertThat(summary.conceptName()).isNull();
        });
        verify(conceptNodeRepository, never()).findAllById(anyIterable());
    }

    @Test
    void practiceStartCreatesAnUnlimitedAttempt() {
        ExamPaper paper = paper();
        paper.setTotalScore(new BigDecimal("5"));
        when(paperRepository.findByIdAndUserIdAndDeleted(PAPER_ID, USER_ID, 0))
                .thenReturn(Optional.of(paper));
        stubLinkAndSnapshots();
        when(attemptRepository
                .findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(PAPER_ID, USER_ID, 0))
                .thenReturn(List.of());
        when(attemptRepository.save(any(ExamAttempt.class))).thenAnswer(invocation -> {
            ExamAttempt attempt = invocation.getArgument(0);
            if (attempt.getId() == null) {
                attempt.setId(200L);
            }
            return attempt;
        });

        ExamApiDtos.StartResponse response = service.start(USER_ID, PAPER_ID, "practice");

        assertThat(response.attemptId()).isEqualTo(200L);
        assertThat(response.mode()).isEqualTo(ExamAttempt.MODE_PRACTICE);
        assertThat(response.deadline()).isNull();
        assertThat(response.resumed()).isFalse();
        assertThat(response.questions()).hasSize(1);
        assertThat(response.savedAnswers()).isEmpty();
        assertThat(response.lastQuestionIndex()).isZero();

        var captor = org.mockito.ArgumentCaptor.forClass(ExamAttempt.class);
        verify(attemptRepository).save(captor.capture());
        ExamAttempt saved = captor.getValue();
        assertThat(saved.getMode()).isEqualTo(ExamAttempt.MODE_PRACTICE);
        assertThat(saved.getStatus()).isEqualTo(ExamAttempt.STATUS_IN_PROGRESS);
        assertThat(saved.getQuestionSnapshotJson()).isEqualTo("snapshots");
    }

    @Test
    void practiceStartResumesExistingAttemptWithSavedProgress() {
        ExamPaper paper = paper();
        paper.setTotalScore(new BigDecimal("5"));
        when(paperRepository.findByIdAndUserIdAndDeleted(PAPER_ID, USER_ID, 0))
                .thenReturn(Optional.of(paper));
        ExamAttempt existing = new ExamAttempt();
        existing.setId(200L);
        existing.setUserId(USER_ID);
        existing.setExamPaperId(PAPER_ID);
        existing.setMode(ExamAttempt.MODE_PRACTICE);
        existing.setStatus(ExamAttempt.STATUS_IN_PROGRESS);
        existing.setStartedAt(Instant.now().minus(1, ChronoUnit.HOURS));
        existing.setTotalScore(new BigDecimal("5"));
        existing.setQuestionSnapshotJson("snapshots");
        existing.setProgressJson(
                "{\"answers\":[{\"questionId\":1,\"answer\":\"saved answer\"}],\"lastQuestionIndex\":1}");
        when(attemptRepository
                .findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(PAPER_ID, USER_ID, 0))
                .thenReturn(List.of(existing));
        when(snapshotService.read(existing)).thenReturn(List.of(snapshot()));

        ExamApiDtos.StartResponse response = service.start(USER_ID, PAPER_ID, "PRACTICE");

        assertThat(response.attemptId()).isEqualTo(200L);
        assertThat(response.mode()).isEqualTo(ExamAttempt.MODE_PRACTICE);
        assertThat(response.resumed()).isTrue();
        assertThat(response.deadline()).isNull();
        assertThat(response.savedAnswers()).singleElement().satisfies(answer -> {
            assertThat(answer.questionId()).isEqualTo(1L);
            assertThat(answer.answer()).isEqualTo("saved answer");
            assertThat(answer.skipped()).isFalse();
        });
        assertThat(response.lastQuestionIndex()).isEqualTo(1);
        verify(attemptRepository, never()).save(any(ExamAttempt.class));
    }

    @Test
    void practiceStartResumesSkippedQuestionMarks() {
        ExamPaper paper = paper();
        paper.setTotalScore(new BigDecimal("10"));
        when(paperRepository.findByIdAndUserIdAndDeleted(PAPER_ID, USER_ID, 0))
                .thenReturn(Optional.of(paper));
        ExamAttempt existing = attempt(200L, ExamAttempt.MODE_PRACTICE, ExamAttempt.STATUS_IN_PROGRESS);
        existing.setQuestionSnapshotJson("snapshots");
        existing.setProgressJson(
                "{\"answers\":[{\"questionId\":1,\"answer\":\"\",\"skipped\":true},"
                        + "{\"questionId\":2,\"answer\":\"kept\",\"skipped\":false}],\"lastQuestionIndex\":1}");
        when(attemptRepository
                .findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(PAPER_ID, USER_ID, 0))
                .thenReturn(List.of(existing));
        when(snapshotService.read(existing)).thenReturn(List.of(snapshot(1L), snapshot(2L)));

        ExamApiDtos.StartResponse response = service.start(USER_ID, PAPER_ID, "practice");

        assertThat(response.resumed()).isTrue();
        assertThat(response.savedAnswers()).hasSize(2);
        assertThat(response.savedAnswers().get(0).skipped()).isTrue();
        assertThat(response.savedAnswers().get(0).answer()).isEmpty();
        assertThat(response.savedAnswers().get(1).skipped()).isFalse();
        assertThat(response.savedAnswers().get(1).answer()).isEqualTo("kept");
        verify(attemptRepository, never()).save(any(ExamAttempt.class));
    }

    @Test
    void examStartDiscardsStaleInProgressExamButKeepsPractice() {
        ExamPaper paper = paper();
        paper.setTotalScore(new BigDecimal("5"));
        when(paperRepository.findByIdAndUserIdAndDeleted(PAPER_ID, USER_ID, 0))
                .thenReturn(Optional.of(paper));
        ExamAttempt staleExam = attempt(300L, ExamAttempt.MODE_EXAM, ExamAttempt.STATUS_IN_PROGRESS);
        staleExam.setQuestionSnapshotJson("old exam snapshot");
        ExamAttempt activePractice = attempt(301L, ExamAttempt.MODE_PRACTICE, ExamAttempt.STATUS_IN_PROGRESS);
        when(attemptRepository
                .findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(PAPER_ID, USER_ID, 0))
                .thenReturn(List.of(staleExam, activePractice));
        stubLinkAndSnapshots();
        when(attemptRepository.save(any(ExamAttempt.class))).thenAnswer(invocation -> {
            ExamAttempt attempt = invocation.getArgument(0);
            if (attempt.getId() == null) {
                attempt.setId(400L);
            }
            return attempt;
        });

        ExamApiDtos.StartResponse response = service.start(USER_ID, PAPER_ID, "EXAM");

        assertThat(staleExam.getDeleted()).isEqualTo(1);
        assertThat(staleExam.getQuestionSnapshotJson()).isNull();
        assertThat(activePractice.getDeleted()).isZero();
        assertThat(response.attemptId()).isEqualTo(400L);
        assertThat(response.mode()).isEqualTo(ExamAttempt.MODE_EXAM);
        assertThat(response.deadline()).isNotNull();
    }

    @Test
    void saveProgressPersistsOnlyKnownQuestionsAndClampsIndex() throws Exception {
        ExamPaper paper = paper();
        ExamAttempt attempt = attempt(200L, ExamAttempt.MODE_PRACTICE, ExamAttempt.STATUS_IN_PROGRESS);
        when(attemptRepository.findByIdAndUserIdAndDeleted(200L, USER_ID, 0))
                .thenReturn(Optional.of(attempt));
        when(snapshotService.read(attempt)).thenReturn(List.of(
                snapshot(1L), snapshot(2L)));

        service.saveProgress(USER_ID, 200L, new ExamApiDtos.SaveProgressRequest(List.of(
                new ExamApiDtos.AnswerItem(1L, "first"),
                new ExamApiDtos.AnswerItem(99L, "unknown"),
                new ExamApiDtos.AnswerItem(2L, "ignored", true)), 9));

        verify(attemptRepository).save(attempt);
        JsonNode progress = new ObjectMapper().readTree(attempt.getProgressJson());
        assertThat(progress.get("lastQuestionIndex").asInt()).isEqualTo(1);
        assertThat(progress.get("answers")).hasSize(2);
        assertThat(progress.get("answers").get(0).get("questionId").asLong()).isEqualTo(1L);
        assertThat(progress.get("answers").get(0).get("answer").asText()).isEqualTo("first");
        assertThat(progress.get("answers").get(1).get("answer").asText()).isEmpty();
        assertThat(progress.get("answers").get(1).get("skipped").asBoolean()).isTrue();
    }

    @Test
    void saveProgressIsRejectedForExamAttempts() {
        ExamAttempt attempt = attempt(200L, ExamAttempt.MODE_EXAM, ExamAttempt.STATUS_IN_PROGRESS);
        when(attemptRepository.findByIdAndUserIdAndDeleted(200L, USER_ID, 0))
                .thenReturn(Optional.of(attempt));

        ApiException ex = catchThrowableOfType(
                () -> service.saveProgress(USER_ID, 200L,
                        new ExamApiDtos.SaveProgressRequest(List.of(), 0)), ApiException.class);

        assertThat(ex.getCode()).isEqualTo("EXAM_NOT_PRACTICE");
        verify(attemptRepository, never()).save(any(ExamAttempt.class));
    }

    @Test
    void abandonClearsOnlyUnsubmittedExamAttempts() {
        ExamAttempt exam = attempt(200L, ExamAttempt.MODE_EXAM, ExamAttempt.STATUS_IN_PROGRESS);
        exam.setQuestionSnapshotJson("snapshot");
        when(attemptRepository.findByIdAndUserIdAndDeleted(200L, USER_ID, 0))
                .thenReturn(Optional.of(exam));

        service.abandon(USER_ID, 200L);

        assertThat(exam.getDeleted()).isEqualTo(1);
        assertThat(exam.getQuestionSnapshotJson()).isNull();
        verify(attemptRepository).save(exam);

        ExamAttempt practice = attempt(201L, ExamAttempt.MODE_PRACTICE, ExamAttempt.STATUS_IN_PROGRESS);
        when(attemptRepository.findByIdAndUserIdAndDeleted(201L, USER_ID, 0))
                .thenReturn(Optional.of(practice));
        service.abandon(USER_ID, 201L);
        assertThat(practice.getDeleted()).isZero();
        verify(attemptRepository, never()).save(practice);

        ExamAttempt submitted = attempt(202L, ExamAttempt.MODE_EXAM, ExamAttempt.STATUS_SUBMITTED);
        when(attemptRepository.findByIdAndUserIdAndDeleted(202L, USER_ID, 0))
                .thenReturn(Optional.of(submitted));
        service.abandon(USER_ID, 202L);
        assertThat(submitted.getDeleted()).isZero();
        verify(attemptRepository, never()).save(submitted);
    }

    @Test
    void detailShowsOnlySubmittedAttemptsWithTheirMode() {
        ExamPaper paper = paper();
        when(paperRepository.findByIdAndUserIdAndDeleted(PAPER_ID, USER_ID, 0))
                .thenReturn(Optional.of(paper));
        when(linkRepository.findByExamPaperIdAndDeletedOrderBySortOrderAsc(PAPER_ID, 0))
                .thenReturn(List.of());
        ExamAttempt inProgress = attempt(200L, ExamAttempt.MODE_PRACTICE, ExamAttempt.STATUS_IN_PROGRESS);
        ExamAttempt submitted = attempt(201L, ExamAttempt.MODE_EXAM, ExamAttempt.STATUS_SUBMITTED);
        submitted.setSubmittedAt(Instant.now());
        submitted.setScore(new BigDecimal("4"));
        when(attemptRepository
                .findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(PAPER_ID, USER_ID, 0))
                .thenReturn(List.of(inProgress, submitted));

        ExamApiDtos.PaperDetail detail = service.detail(USER_ID, PAPER_ID);

        assertThat(detail.attempts()).singleElement().satisfies(summary -> {
            assertThat(summary.id()).isEqualTo(201L);
            assertThat(summary.mode()).isEqualTo(ExamAttempt.MODE_EXAM);
        });
    }

    private ExamApiDtos.PaperRequest request(Long conceptNodeId) {
        return new ExamApiDtos.PaperRequest("Unit 5", "UNIT", 60, conceptNodeId);
    }

    private void stubLinkAndSnapshots() {
        ExamPaperQuestion link = new ExamPaperQuestion();
        link.setExamPaperId(PAPER_ID);
        link.setQuestionId(1L);
        link.setScore(new BigDecimal("5"));
        when(linkRepository.findByExamPaperIdAndDeletedOrderBySortOrderAsc(PAPER_ID, 0))
                .thenReturn(List.of(link));
        when(snapshotService.snapshotsForLinks(any())).thenReturn(List.of(snapshot()));
        when(snapshotService.serialize(any())).thenReturn("snapshots");
    }

    private static ExamAttempt attempt(Long id, String mode, String status) {
        ExamAttempt attempt = new ExamAttempt();
        attempt.setId(id);
        attempt.setUserId(USER_ID);
        attempt.setExamPaperId(PAPER_ID);
        attempt.setMode(mode);
        attempt.setStatus(status);
        attempt.setStartedAt(Instant.now());
        attempt.setTotalScore(new BigDecimal("5"));
        return attempt;
    }

    private static ExamQuestionSnapshot snapshot() {
        return snapshot(1L);
    }

    private static ExamQuestionSnapshot snapshot(Long questionId) {
        return new ExamQuestionSnapshot(questionId, "exam-q" + questionId, "MCQ", "Question " + questionId,
                List.of("a", "b"), "a", "", null, List.of(), new BigDecimal("5"));
    }

    private ExamPaper paper() {
        ExamPaper paper = new ExamPaper();
        paper.setId(PAPER_ID);
        paper.setUserId(USER_ID);
        paper.setName("Unit 5");
        paper.setTag("UNIT");
        paper.setDurationMinutes(60);
        paper.setTotalScore(BigDecimal.ZERO);
        paper.setCreatedAt(Instant.now());
        paper.setUpdatedAt(Instant.now());
        return paper;
    }

    private ConceptNode concept() {
        ConceptNode node = new ConceptNode();
        node.setId(CONCEPT_ID);
        node.setNodeType(ConceptNodeType.KNOWLEDGE);
        node.setName("一般现在时");
        node.setPath("/1/");
        node.setDepth(1);
        return node;
    }
}
