package com.techenglish.sync;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import com.techenglish.concept.ConceptNode;
import com.techenglish.concept.ConceptNodeRepository;
import com.techenglish.concept.ConceptNodeType;
import com.techenglish.dictionary.DictionaryProperties;
import com.techenglish.dictionary.DictionaryType;
import com.techenglish.dictionary.DictionaryWord;
import com.techenglish.dictionary.DictionaryWordRepository;
import com.techenglish.dictionary.WordTag;
import com.techenglish.dictionary.YoudaoOnlineDictionaryProvider;
import com.techenglish.dictionary.WordTagLink;
import com.techenglish.dictionary.WordTagLinkRepository;
import com.techenglish.dictionary.WordTagRepository;
import com.techenglish.exam.ExamApiDtos;
import com.techenglish.exam.ExamAttempt;
import com.techenglish.exam.ExamAttemptQuestion;
import com.techenglish.exam.ExamAttemptQuestionRepository;
import com.techenglish.exam.ExamAttemptRepository;
import com.techenglish.exam.ExamGradingService;
import com.techenglish.exam.ExamPaper;
import com.techenglish.exam.ExamPaperQuestion;
import com.techenglish.exam.ExamPaperQuestionRepository;
import com.techenglish.exam.ExamPaperRepository;
import com.techenglish.exam.ExamPaperService;
import com.techenglish.identity.AuthService;
import com.techenglish.identity.IdentityDtos;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionRepository;
import com.techenglish.reading.ReadingArticle;
import com.techenglish.reading.ReadingArticleRepository;
import com.techenglish.reading.ReadingDtos;
import com.techenglish.reading.ReadingNote;
import com.techenglish.reading.ReadingNoteRepository;
import com.techenglish.reading.ReadingProgress;
import com.techenglish.reading.ReadingProgressRepository;
import com.techenglish.reading.ReadingService;
import com.techenglish.reading.ReadingSession;
import com.techenglish.reading.ReadingSessionRepository;
import com.techenglish.reading.ReadingSourceType;
import com.techenglish.reading.ReadingTag;
import com.techenglish.reading.ReadingTagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pull scoping (owner's papers, global concept tree, tombstones included) and
 * the offline-attempt push (startedAt rebuilt from elapsed, grading delegated).
 */
class SyncServiceTest {

    private static final long USER_ID = 1L;
    private static final long OTHER_USER_ID = 2L;
    private static final long PAPER_ID = 10L;
    private static final long NEW_ATTEMPT_ID = 500L;

    private final ConceptNodeRepository conceptNodeRepository = mock(ConceptNodeRepository.class);
    private final ExamPaperRepository paperRepository = mock(ExamPaperRepository.class);
    private final ExamPaperQuestionRepository paperQuestionRepository =
            mock(ExamPaperQuestionRepository.class);
    private final QuestionRepository questionRepository = mock(QuestionRepository.class);
    private final ExamAttemptRepository attemptRepository = mock(ExamAttemptRepository.class);
    private final ExamAttemptQuestionRepository attemptQuestionRepository =
            mock(ExamAttemptQuestionRepository.class);
    private final WordTagRepository wordTagRepository = mock(WordTagRepository.class);
    private final WordTagLinkRepository wordTagLinkRepository = mock(WordTagLinkRepository.class);
    private final DictionaryWordRepository dictionaryWordRepository =
            mock(DictionaryWordRepository.class);
    private final ExamGradingService gradingService = mock(ExamGradingService.class);
    private final ExamPaperService paperService = mock(ExamPaperService.class);
    private final AuthService authService = mock(AuthService.class);
    private final DictionaryProperties dictionaryProperties = new DictionaryProperties();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ReadingTagRepository readingTagRepository = mock(ReadingTagRepository.class);
    private final ReadingArticleRepository readingArticleRepository =
            mock(ReadingArticleRepository.class);
    private final ReadingNoteRepository readingNoteRepository = mock(ReadingNoteRepository.class);
    private final ReadingProgressRepository readingProgressRepository =
            mock(ReadingProgressRepository.class);
    private final ReadingSessionRepository readingSessionRepository =
            mock(ReadingSessionRepository.class);
    private final ReadingService readingService = mock(ReadingService.class);

    private final SyncService service = new SyncService(conceptNodeRepository, paperRepository,
            paperQuestionRepository, questionRepository, attemptRepository, attemptQuestionRepository,
            wordTagRepository, wordTagLinkRepository, dictionaryWordRepository, gradingService,
            paperService, authService, dictionaryProperties, objectMapper,
            readingTagRepository, readingArticleRepository, readingNoteRepository,
            readingProgressRepository, readingSessionRepository, readingService);

    @BeforeEach
    void stubCommon() {
        when(authService.me(USER_ID)).thenReturn(new IdentityDtos.MeResponse(
                new IdentityDtos.UserDto(USER_ID, "me@test.dev", "Me"),
                new IdentityDtos.ProfileDto(null, null, 75, "A2", List.of(), List.of(), "zh-CN", true)));
    }

    @Test
    void fullPullScopesToOwnerAndCarriesTombstones() {
        ConceptNode root = conceptNode(1L, null, ConceptNodeType.ROOT, "根目录");
        ConceptNode knowledge = conceptNode(2L, 1L, ConceptNodeType.KNOWLEDGE, "可数名词");
        when(conceptNodeRepository.findAllByOrderByPathAscSortOrderAscIdAsc())
                .thenReturn(List.of(root, knowledge));

        ExamPaper mine = paper(PAPER_ID, USER_ID);
        mine.setConceptNodeId(2L);
        when(paperRepository.findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0)).thenReturn(List.of(mine));

        ExamPaperQuestion link = new ExamPaperQuestion();
        link.setId(100L);
        link.setExamPaperId(PAPER_ID);
        link.setQuestionId(900L);
        link.setScore(new BigDecimal("1"));
        link.setSortOrder(0);
        ExamPaperQuestion tombstone = new ExamPaperQuestion();
        tombstone.setId(101L);
        tombstone.setExamPaperId(PAPER_ID);
        tombstone.setQuestionId(901L);
        tombstone.setScore(new BigDecimal("1"));
        tombstone.setSortOrder(1);
        tombstone.setDeleted(1);
        when(paperQuestionRepository.findByExamPaperIdIn(List.of(PAPER_ID)))
                .thenReturn(List.of(link, tombstone));

        Question live = question(900L, "exam-q900");
        Question dead = question(901L, "exam-q901");
        dead.setDeleted(1);
        when(questionRepository.findAllById(any())).thenReturn(List.of(live, dead));

        WordTag tag = new WordTag();
        tag.setId(5L);
        tag.setName("高频");
        when(wordTagRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of(tag));
        when(wordTagLinkRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of());

        ExamAttempt attempt = new ExamAttempt();
        attempt.setId(200L);
        attempt.setUserId(USER_ID);
        attempt.setExamPaperId(PAPER_ID);
        attempt.setStatus(ExamAttempt.STATUS_SUBMITTED);
        attempt.setStartedAt(Instant.now().minusSeconds(600));
        attempt.setTotalScore(new BigDecimal("5"));
        when(attemptRepository.findByUserIdOrderByIdAsc(USER_ID)).thenReturn(List.of(attempt));
        when(attemptQuestionRepository.findByAttemptIdInOrderByIdAsc(List.of(200L))).thenReturn(List.of());

        SyncDtos.PullResponse pull = service.pull(USER_ID, null);

        assertThat(pull.full()).isTrue();
        assertThat(pull.conceptNodes()).hasSize(2);
        assertThat(pull.papers()).singleElement()
                .extracting(SyncDtos.PaperRow::conceptNodeId)
                .isEqualTo(2L);
        assertThat(pull.paperQuestions()).hasSize(2);
        // 墓碑行照发：客户端据此删除本地缓存。
        assertThat(pull.paperQuestions()).anyMatch(row -> row.deleted() == 1);
        assertThat(pull.questions()).hasSize(2);
        assertThat(pull.questions()).anyMatch(row -> row.deleted() == 1);
        assertThat(pull.wordTags()).hasSize(1);
        assertThat(pull.attempts()).hasSize(1);
        assertThat(pull.attempts().get(0).mode()).isEqualTo(ExamAttempt.MODE_EXAM);
        assertThat(pull.profile()).isNotNull();
    }

    @Test
    void pullIncludesPracticeProgressOnlyForInProgressPracticeAttempts() {
        when(conceptNodeRepository.findAllByOrderByPathAscSortOrderAscIdAsc()).thenReturn(List.of());
        when(paperRepository.findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0)).thenReturn(List.of());
        when(wordTagRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of());
        when(wordTagLinkRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of());
        when(attemptQuestionRepository.findByAttemptIdInOrderByIdAsc(any())).thenReturn(List.of());

        ExamAttempt practice = new ExamAttempt();
        practice.setId(201L);
        practice.setUserId(USER_ID);
        practice.setExamPaperId(PAPER_ID);
        practice.setMode(ExamAttempt.MODE_PRACTICE);
        practice.setStatus(ExamAttempt.STATUS_IN_PROGRESS);
        practice.setStartedAt(Instant.now().minusSeconds(60));
        practice.setTotalScore(new BigDecimal("5"));
        practice.setProgressJson("{\"answers\":[{\"questionId\":900,\"answer\":\"\","
                + "\"skipped\":true},{\"questionId\":901,\"answer\":\"went\",\"skipped\":false}],"
                + "\"lastQuestionIndex\":1}");

        ExamAttempt submitted = new ExamAttempt();
        submitted.setId(202L);
        submitted.setUserId(USER_ID);
        submitted.setExamPaperId(PAPER_ID);
        submitted.setMode(ExamAttempt.MODE_PRACTICE);
        submitted.setStatus(ExamAttempt.STATUS_SUBMITTED);
        submitted.setStartedAt(Instant.now().minusSeconds(30));
        submitted.setTotalScore(new BigDecimal("5"));
        submitted.setProgressJson(null);

        when(attemptRepository.findByUserIdOrderByIdAsc(USER_ID)).thenReturn(List.of(practice, submitted));

        SyncDtos.PullResponse pull = service.pull(USER_ID, null);

        assertThat(pull.attempts()).hasSize(2);
        SyncDtos.AttemptRow live = pull.attempts().get(0);
        assertThat(live.mode()).isEqualTo(ExamAttempt.MODE_PRACTICE);
        assertThat(live.progress()).isNotNull();
        assertThat(live.progress().lastQuestionIndex()).isEqualTo(1);
        assertThat(live.progress().answers()).hasSize(2);
        assertThat(live.progress().answers().get(0).questionId()).isEqualTo(900L);
        assertThat(live.progress().answers().get(0).skipped()).isTrue();
        assertThat(live.progress().answers().get(1).answer()).isEqualTo("went");
        assertThat(pull.attempts().get(1).progress()).isNull();
    }

    @Test
    void pushPracticeSavesProgressOnResumedPracticeAttempt() {
        when(paperService.start(USER_ID, PAPER_ID, ExamAttempt.MODE_PRACTICE))
                .thenReturn(new ExamApiDtos.StartResponse(
                        NEW_ATTEMPT_ID, PAPER_ID, "Unit test", "单元测验",
                        ExamAttempt.MODE_PRACTICE, 30, new BigDecimal("5"),
                        Instant.now().minusSeconds(60), null, true,
                        List.of(), 0, List.of()));
        ExamAttempt saved = new ExamAttempt();
        saved.setId(NEW_ATTEMPT_ID);
        saved.setUserId(USER_ID);
        saved.setExamPaperId(PAPER_ID);
        saved.setMode(ExamAttempt.MODE_PRACTICE);
        saved.setStatus(ExamAttempt.STATUS_IN_PROGRESS);
        saved.setStartedAt(Instant.now().minusSeconds(60));
        saved.setTotalScore(new BigDecimal("5"));
        saved.setProgressJson("{\"answers\":[{\"questionId\":900,\"answer\":\"\","
                + "\"skipped\":true}],\"lastQuestionIndex\":3}");
        when(attemptRepository.findByIdAndUserIdAndDeleted(NEW_ATTEMPT_ID, USER_ID, 0))
                .thenReturn(Optional.of(saved));

        SyncDtos.PushPracticeResponse response = service.pushPractice(USER_ID,
                new SyncDtos.PushPracticeRequest(PAPER_ID, List.of(
                        new ExamApiDtos.AnswerItem(900L, "", true)), 3));

        ArgumentCaptor<ExamApiDtos.SaveProgressRequest> captor =
                ArgumentCaptor.forClass(ExamApiDtos.SaveProgressRequest.class);
        verify(paperService).saveProgress(org.mockito.ArgumentMatchers.eq(USER_ID),
                org.mockito.ArgumentMatchers.eq(NEW_ATTEMPT_ID), captor.capture());
        assertThat(captor.getValue().lastQuestionIndex()).isEqualTo(3);
        assertThat(captor.getValue().answers()).hasSize(1);
        assertThat(captor.getValue().answers().get(0).skipped()).isTrue();
        verify(attemptRepository).flush();
        assertThat(response.attemptId()).isEqualTo(NEW_ATTEMPT_ID);
        assertThat(response.progress()).isNotNull();
        assertThat(response.progress().answers().get(0).skipped()).isTrue();
    }

    @Test
    void pushPracticeWithoutPaperIdIsRejected() {
        ApiException ex = catchThrowableOfType(
                () -> service.pushPractice(USER_ID,
                        new SyncDtos.PushPracticeRequest(null, List.of(), 0)),
                ApiException.class);
        assertThat(ex.getCode()).isEqualTo("SYNC_PAPER_REQUIRED");
    }

    @Test
    void deltaPullFiltersUnchangedRows() {
        Instant since = Instant.now().minus(60, ChronoUnit.SECONDS);

        ConceptNode stale = conceptNode(1L, null, ConceptNodeType.ROOT, "根目录");
        stampUpdated(stale, Instant.now().minus(2, ChronoUnit.HOURS));
        when(conceptNodeRepository.findAllByOrderByPathAscSortOrderAscIdAsc()).thenReturn(List.of(stale));
        when(paperRepository.findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0)).thenReturn(List.of());
        when(wordTagRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of());
        when(wordTagLinkRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of());
        when(attemptRepository.findByUserIdOrderByIdAsc(USER_ID)).thenReturn(List.of());

        SyncDtos.PullResponse pull = service.pull(USER_ID, since);

        assertThat(pull.full()).isFalse();
        assertThat(pull.conceptNodes()).isEmpty();
        assertThat(pull.papers()).isEmpty();
        // serverTime 在读取前捕获，可作为下次增量游标。
        assertThat(pull.serverTime()).isAfter(since);
    }

    @Test
    void deltaPullStillEmitsDeletedTombstonesEvenWhenNotRecentlyUpdated() {
        // ExamPaperService.delete 只翻 deleted 标志不动 updated_at：老行软删后靠墓碑兜底。
        Instant since = Instant.now().minus(60, ChronoUnit.SECONDS);
        WordTag deletedTag = new WordTag();
        deletedTag.setId(7L);
        deletedTag.setName("旧标签");
        deletedTag.setDeleted(1);
        when(wordTagRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of(deletedTag));
        when(conceptNodeRepository.findAllByOrderByPathAscSortOrderAscIdAsc()).thenReturn(List.of());
        when(paperRepository.findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0)).thenReturn(List.of());
        when(wordTagLinkRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of());
        when(attemptRepository.findByUserIdOrderByIdAsc(USER_ID)).thenReturn(List.of());

        SyncDtos.PullResponse pull = service.pull(USER_ID, since);

        assertThat(pull.wordTags()).hasSize(1);
        assertThat(pull.wordTags().get(0).deleted()).isEqualTo(1);
    }

    @Test
    void pushAttemptRebuildsStartedAtFromElapsedAndDelegatesToGrading() {
        Question mcq = question(900L, "exam-q900");
        mcq.setType("MCQ");
        mcq.setOptionsJson("[\"went\",\"goes\"]");
        mcq.setAnswer("went");

        ExamPaper paper = paper(PAPER_ID, USER_ID);
        when(paperService.requirePaper(USER_ID, PAPER_ID)).thenReturn(paper);
        when(attemptRepository.save(any(ExamAttempt.class))).thenAnswer(inv -> {
            ExamAttempt saved = inv.getArgument(0);
            setEntityId(saved, NEW_ATTEMPT_ID);
            return saved;
        });
        when(gradingService.submit(anyLong(), anyLong(), any())).thenReturn(new ExamApiDtos.SubmitResponse(
                NEW_ATTEMPT_ID, PAPER_ID, "Unit test", "单元测验", ExamAttempt.STATUS_SUBMITTED,
                ExamAttempt.MODE_EXAM, new BigDecimal("5"), new BigDecimal("5"), false, 120,
                Instant.now(), List.of()));

        SyncDtos.PushAttemptResponse response = service.pushAttempt(USER_ID,
                new SyncDtos.PushAttemptRequest(PAPER_ID, 120, List.of(
                        new ExamApiDtos.AnswerItem(900L, "went"))));

        ArgumentCaptor<ExamAttempt> attemptCaptor = ArgumentCaptor.forClass(ExamAttempt.class);
        verify(attemptRepository).save(attemptCaptor.capture());
        ExamAttempt saved = attemptCaptor.getValue();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getExamPaperId()).isEqualTo(PAPER_ID);
        assertThat(saved.getStatus()).isEqualTo(ExamAttempt.STATUS_IN_PROGRESS);
        // startedAt = 服务器 now - elapsedSeconds：免疫手机时钟偏差。
        assertThat(saved.getStartedAt()).isAfter(Instant.now().minus(150, ChronoUnit.SECONDS));
        assertThat(saved.getStartedAt()).isBefore(Instant.now().minus(90, ChronoUnit.SECONDS));
        assertThat(saved.getTotalScore()).isEqualByComparingTo("5");

        ArgumentCaptor<ExamApiDtos.SubmitRequest> requestCaptor =
                ArgumentCaptor.forClass(ExamApiDtos.SubmitRequest.class);
        verify(gradingService).submit(anyLong(), anyLong(), requestCaptor.capture());
        assertThat(requestCaptor.getValue().answers()).hasSize(1);
        assertThat(requestCaptor.getValue().answers().get(0).answer()).isEqualTo("went");

        assertThat(response.attemptId()).isEqualTo(NEW_ATTEMPT_ID);
        assertThat(response.score()).isEqualByComparingTo("5");
    }

    @Test
    void pushAttemptKeepsPracticeModeAndSkippedFlags() {
        ExamPaper paper = paper(PAPER_ID, USER_ID);
        when(paperService.requirePaper(USER_ID, PAPER_ID)).thenReturn(paper);
        when(attemptRepository.save(any(ExamAttempt.class))).thenAnswer(inv -> {
            ExamAttempt saved = inv.getArgument(0);
            setEntityId(saved, NEW_ATTEMPT_ID);
            return saved;
        });
        when(gradingService.submit(anyLong(), anyLong(), any())).thenReturn(new ExamApiDtos.SubmitResponse(
                NEW_ATTEMPT_ID, PAPER_ID, "Unit test", "单元测验", ExamAttempt.STATUS_SUBMITTED,
                ExamAttempt.MODE_PRACTICE, BigDecimal.ZERO, new BigDecimal("5"), false, null,
                Instant.now(), List.of()));

        service.pushAttempt(USER_ID, new SyncDtos.PushAttemptRequest(PAPER_ID, null, List.of(
                new ExamApiDtos.AnswerItem(900L, "", true),
                new ExamApiDtos.AnswerItem(901L, "went")), "PRACTICE"));

        ArgumentCaptor<ExamAttempt> attemptCaptor = ArgumentCaptor.forClass(ExamAttempt.class);
        verify(attemptRepository).save(attemptCaptor.capture());
        assertThat(attemptCaptor.getValue().getMode()).isEqualTo(ExamAttempt.MODE_PRACTICE);

        ArgumentCaptor<ExamApiDtos.SubmitRequest> requestCaptor =
                ArgumentCaptor.forClass(ExamApiDtos.SubmitRequest.class);
        verify(gradingService).submit(anyLong(), anyLong(), requestCaptor.capture());
        assertThat(requestCaptor.getValue().answers()).hasSize(2);
        assertThat(requestCaptor.getValue().answers().get(0).skipped()).isTrue();
        assertThat(requestCaptor.getValue().answers().get(1).answer()).isEqualTo("went");
    }

    @Test
    void pushAttemptPracticeReusesInProgressPracticeAttempt() {
        ExamPaper paper = paper(PAPER_ID, USER_ID);
        when(paperService.requirePaper(USER_ID, PAPER_ID)).thenReturn(paper);
        ExamAttempt existing = new ExamAttempt();
        existing.setId(777L);
        existing.setUserId(USER_ID);
        existing.setExamPaperId(PAPER_ID);
        existing.setMode(ExamAttempt.MODE_PRACTICE);
        existing.setStatus(ExamAttempt.STATUS_IN_PROGRESS);
        when(attemptRepository.findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(
                PAPER_ID, USER_ID, 0)).thenReturn(List.of(existing));
        when(gradingService.submit(anyLong(), anyLong(), any())).thenReturn(new ExamApiDtos.SubmitResponse(
                777L, PAPER_ID, "Unit test", "单元测验", ExamAttempt.STATUS_SUBMITTED,
                ExamAttempt.MODE_PRACTICE, new BigDecimal("5"), new BigDecimal("5"), false, null,
                Instant.now(), List.of()));

        service.pushAttempt(USER_ID, new SyncDtos.PushAttemptRequest(PAPER_ID, null, List.of(
                new ExamApiDtos.AnswerItem(900L, "went")), "PRACTICE"));

        verify(attemptRepository, org.mockito.Mockito.never()).save(any(ExamAttempt.class));
        verify(gradingService).submit(org.mockito.ArgumentMatchers.eq(USER_ID),
                org.mockito.ArgumentMatchers.eq(777L), any());
    }

    @Test
    void pushAttemptRejectsUnknownMode() {
        ExamPaper paper = paper(PAPER_ID, USER_ID);
        when(paperService.requirePaper(USER_ID, PAPER_ID)).thenReturn(paper);

        ApiException ex = catchThrowableOfType(
                () -> service.pushAttempt(USER_ID,
                        new SyncDtos.PushAttemptRequest(PAPER_ID, 0, List.of(), "OTHER")),
                ApiException.class);
        assertThat(ex.getCode()).isEqualTo("SYNC_MODE_INVALID");
    }

    @Test
    void pushAttemptClampsAbsurdElapsedTimes() {
        ExamPaper paper = paper(PAPER_ID, USER_ID);
        when(paperService.requirePaper(USER_ID, PAPER_ID)).thenReturn(paper);
        // save 分配 id:submit(anyLong()) 的 stub 需要非 null 的 attemptId 才能命中。
        when(attemptRepository.save(any(ExamAttempt.class))).thenAnswer(inv -> {
            ExamAttempt saved = inv.getArgument(0);
            setEntityId(saved, NEW_ATTEMPT_ID);
            return saved;
        });
        when(gradingService.submit(anyLong(), anyLong(), any())).thenReturn(new ExamApiDtos.SubmitResponse(
                NEW_ATTEMPT_ID, PAPER_ID, "Unit test", "单元测验", ExamAttempt.STATUS_SUBMITTED,
                ExamAttempt.MODE_EXAM, BigDecimal.ZERO, new BigDecimal("5"), false, 0,
                Instant.now(), List.of()));

        service.pushAttempt(USER_ID, new SyncDtos.PushAttemptRequest(PAPER_ID, null, List.of()));
        service.pushAttempt(USER_ID, new SyncDtos.PushAttemptRequest(PAPER_ID, Integer.MAX_VALUE, List.of()));

        ArgumentCaptor<ExamAttempt> captor = ArgumentCaptor.forClass(ExamAttempt.class);
        verify(attemptRepository, org.mockito.Mockito.times(2)).save(captor.capture());
        List<ExamAttempt> saved = captor.getAllValues();
        // null → 0 秒（now）；MAX_VALUE → 封顶 30 天。
        assertThat(saved.get(0).getStartedAt()).isAfter(Instant.now().minus(10, ChronoUnit.SECONDS));
        assertThat(saved.get(1).getStartedAt()).isBefore(Instant.now().minus(29 * 24 * 3600L, ChronoUnit.SECONDS));
    }

    @Test
    void pushAttemptWithoutPaperIdIsRejected() {
        ApiException ex = catchThrowableOfType(
                () -> service.pushAttempt(USER_ID,
                        new SyncDtos.PushAttemptRequest(null, 0, List.of())),
                ApiException.class);
        assertThat(ex.getCode()).isEqualTo("SYNC_PAPER_REQUIRED");
    }

    @Test
    void publicContentPullReturnsAllPapersAndNoPersonalData() {
        ConceptNode knowledge = conceptNode(2L, 1L, ConceptNodeType.KNOWLEDGE, "可数名词");
        when(conceptNodeRepository.findAllByOrderByPathAscSortOrderAscIdAsc())
                .thenReturn(List.of(knowledge));

        ExamPaper mine = paper(PAPER_ID, USER_ID);
        mine.setConceptNodeId(2L);
        ExamPaper other = paper(11L, OTHER_USER_ID);
        when(paperRepository.findAllByOrderByIdAsc()).thenReturn(List.of(mine, other));

        ExamPaperQuestion mineLink = new ExamPaperQuestion();
        mineLink.setId(100L);
        mineLink.setExamPaperId(PAPER_ID);
        mineLink.setQuestionId(900L);
        mineLink.setScore(new BigDecimal("1"));
        mineLink.setSortOrder(0);
        ExamPaperQuestion otherLink = new ExamPaperQuestion();
        otherLink.setId(102L);
        otherLink.setExamPaperId(11L);
        otherLink.setQuestionId(902L);
        otherLink.setScore(new BigDecimal("2"));
        otherLink.setSortOrder(0);
        when(paperQuestionRepository.findByExamPaperIdIn(List.of(PAPER_ID, 11L)))
                .thenReturn(List.of(mineLink, otherLink));

        Question live = question(900L, "exam-q900");
        Question otherQuestion = question(902L, "exam-q902");
        when(questionRepository.findAllById(any())).thenReturn(List.of(live, otherQuestion));
        when(wordTagRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of());
        when(wordTagLinkRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of());

        SyncDtos.PullResponse content = service.content(null);

        assertThat(content.full()).isTrue();
        assertThat(content.profile()).isNull();
        assertThat(content.attempts()).isEmpty();
        assertThat(content.attemptQuestions()).isEmpty();
        assertThat(content.conceptNodes()).hasSize(1);
        // 公开内容不按账号过滤：未登录也能拿到全部在册试卷与题目。
        assertThat(content.papers()).hasSize(2);
        assertThat(content.paperQuestions()).hasSize(2);
        assertThat(content.questions()).hasSize(2);
        assertThat(content.dictionaryWords()).isEmpty();
        // 未触碰个人历史与 profile 查询。
        org.mockito.Mockito.verify(attemptRepository, org.mockito.Mockito.never())
                .findByUserIdOrderByIdAsc(any());
    }

    @Test
    void publicContentPullIncludesDictionaryWordsAndFiltersBySince() {
        Instant since = Instant.now().minus(60, ChronoUnit.SECONDS);
        DictionaryWord fresh = dictionaryWord(31L, "newword", DictionaryType.EN_ZH);
        stampUpdated(fresh, Instant.now());
        DictionaryWord stale = dictionaryWord(32L, "oldword", DictionaryType.EN_ZH);
        stampUpdated(stale, since.minusSeconds(3600));
        DictionaryWord tombstone = dictionaryWord(33L, "goneword", DictionaryType.EN_ZH);
        tombstone.setDeleted(1);
        stampUpdated(tombstone, since.minusSeconds(3600));
        when(dictionaryWordRepository.findAllByOrderByIdAsc())
                .thenReturn(List.of(fresh, stale, tombstone));
        when(conceptNodeRepository.findAllByOrderByPathAscSortOrderAscIdAsc()).thenReturn(List.of());
        when(paperRepository.findAllByOrderByIdAsc()).thenReturn(List.of());
        when(wordTagRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of());
        when(wordTagLinkRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of());

        SyncDtos.PullResponse content = service.content(since);

        assertThat(content.dictionaryWords())
                .extracting(SyncDtos.DictionaryWordRow::word)
                .containsExactlyInAnyOrder("newword", "goneword");
        assertThat(content.dictionaryWords()).anyMatch(row -> row.deleted() == 1);
        // 全量拉取应拿到全部缓存单词。
        SyncDtos.PullResponse full = service.content(null);
        assertThat(full.dictionaryWords()).hasSize(3);
    }

    @Test
    void pushWordsInsertsMissingAndKeepsExisting() {
        DictionaryWord existing = dictionaryWord(41L, "apple", DictionaryType.EN_ZH);
        stampUpdated(existing, Instant.now().minusSeconds(300));
        when(dictionaryWordRepository
                .findFirstByWordLowerAndDictionaryTypeOrderByIdDesc("apple", DictionaryType.EN_ZH))
                .thenReturn(Optional.of(existing));
        when(dictionaryWordRepository
                .findFirstByWordLowerAndDictionaryTypeOrderByIdDesc("newword", DictionaryType.EN_ZH))
                .thenReturn(Optional.empty());
        when(dictionaryWordRepository.saveAndFlush(any(DictionaryWord.class)))
                .thenAnswer(invocation -> {
                    DictionaryWord saved = invocation.getArgument(0);
                    setEntityId(saved, 77L);
                    return saved;
                });

        SyncDtos.DictionaryWordRow appleRow = new SyncDtos.DictionaryWordRow(
                -1L, YoudaoOnlineDictionaryProvider.syntheticId("apple"), "Apple", "apple",
                "EN_ZH", "youdao-online", "en", "en2ch", "ˈæpl", "ˈæpl",
                "[\"ˈæpl\"]", "[{\"index\":0,\"text\":\"n. 苹果\"}]", "[]", "[]", "[]", "[]",
                Instant.now(), 0);
        SyncDtos.DictionaryWordRow newRow = new SyncDtos.DictionaryWordRow(
                -2L, YoudaoOnlineDictionaryProvider.syntheticId("newword"), "newword", "newword",
                "EN_ZH", "youdao-online", "en", "en2ch", "", "",
                "[]", "[{\"index\":0,\"text\":\"n. 新词\"}]", "[]", "[]", "[]", "[]",
                Instant.now(), 0);

        SyncDtos.PushWordsResponse response = service.pushWords(
                new SyncDtos.PushWordsRequest(List.of(appleRow, newRow)));

        assertThat(response.received()).isEqualTo(2);
        assertThat(response.inserted()).isEqualTo(1);
        assertThat(response.words()).extracting(SyncDtos.DictionaryWordRow::word)
                .containsExactly("apple", "newword");
        // 已存在的 apple 不被覆盖，新词由服务端生成 id。
        assertThat(response.words().get(0).id()).isEqualTo(41L);
        assertThat(response.words().get(1).id()).isEqualTo(77L);
        ArgumentCaptor<DictionaryWord> captor = ArgumentCaptor.forClass(DictionaryWord.class);
        verify(dictionaryWordRepository).saveAndFlush(captor.capture());
        DictionaryWord saved = captor.getValue();
        assertThat(saved.getWordLower()).isEqualTo("newword");
        assertThat(saved.getDictionaryType()).isEqualTo(DictionaryType.EN_ZH);
        assertThat(saved.getEntryId())
                .isEqualTo(YoudaoOnlineDictionaryProvider.syntheticId("newword"));
    }

    @Test
    void pullOnlySeesOwnPapersAndAttempts() {
        // 其他用户的试卷/作答根本不该被查询：pull 只按 userId 查 paper/attempt。
        when(paperRepository.findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0)).thenReturn(List.of());
        when(conceptNodeRepository.findAllByOrderByPathAscSortOrderAscIdAsc()).thenReturn(List.of());
        when(wordTagRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of());
        when(wordTagLinkRepository.findAllByOrderByIdAscIncludingDeleted()).thenReturn(List.of());
        when(attemptRepository.findByUserIdOrderByIdAsc(USER_ID)).thenReturn(List.of());

        SyncDtos.PullResponse pull = service.pull(USER_ID, null);
        assertThat(pull.papers()).isEmpty();
        assertThat(pull.attempts()).isEmpty();
        // 仓库方法必须以 userId 为作用域调用。
        verify(paperRepository).findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0);
        verify(attemptRepository).findByUserIdOrderByIdAsc(USER_ID);
    }

    @Test
    void publicContentPullIncludesReadingArticlesTagsQuestionsAndTombstones() {
        ReadingTag tag = new ReadingTag();
        setEntityId(tag, 3L);
        tag.setName("雅思学术");
        tag.setSourceType(ReadingSourceType.IELTS);
        tag.setSortOrder(10);
        tag.setEnableStatus(0);
        ReadingArticle article = readingArticle(7L, "Asynchronous Work");
        ReadingArticle dead = readingArticle(8L, "Removed Article");
        dead.setDeleted(1);
        stampUpdated(dead, Instant.now().minus(3600, ChronoUnit.SECONDS));
        Question readingQuestion = question(910L, "rq-7-1");
        readingQuestion.setDomain(Question.DOMAIN_READING);
        readingQuestion.setArticleId(7L);
        readingQuestion.setType("MCQ");
        readingQuestion.setPrompt("What is the main idea?");
        readingQuestion.setOptionsJson("[\"A\",\"B\"]");
        readingQuestion.setAnswer("A");
        readingQuestion.setSortOrder(1);

        when(readingTagRepository.findAllByOrderBySortOrderAscIdAsc()).thenReturn(List.of(tag));
        when(readingArticleRepository.findAllIncludingDeleted()).thenReturn(List.of(article, dead));
        when(questionRepository.findStaticReading(Question.DOMAIN_READING))
                .thenReturn(List.of(readingQuestion));

        SyncDtos.PullResponse content = service.content(null);

        assertThat(content.readingTags()).singleElement().satisfies(row -> {
            assertThat(row.id()).isEqualTo(3L);
            assertThat(row.name()).isEqualTo("雅思学术");
            assertThat(row.enabled()).isTrue();
        });
        assertThat(content.readingArticles()).hasSize(2);
        assertThat(content.readingArticles()).anyMatch(row -> row.deleted() == 1);
        assertThat(content.readingArticles().get(0).contentMd()).contains("Asynchronous");
        assertThat(content.readingQuestions()).singleElement().satisfies(row -> {
            assertThat(row.articleId()).isEqualTo(7L);
            assertThat(row.answer()).isEqualTo("A");
            assertThat(row.optionsJson()).contains("A");
        });
        assertThat(content.readingNotes()).isEmpty();
        assertThat(content.readingProgress()).isEmpty();
        assertThat(content.readingSessions()).isEmpty();
    }

    @Test
    void personalPullIncludesReadingNotesProgressAndSessions() {
        ReadingNote fresh = readingNote(51L, 7L);
        fresh.setNoteType("SENTENCE");
        fresh.setSelectedText("A sentence from the article.");
        fresh.setMemo("my note");
        fresh.setAiJson("{\"translation\":\"翻译\"}");
        stampUpdated(fresh, Instant.now());
        ReadingNote tombstone = readingNote(52L, 7L);
        tombstone.setDeleted(1);
        stampUpdated(tombstone, Instant.now().minus(3600, ChronoUnit.SECONDS));
        when(readingNoteRepository.findByUserIdOrderByIdAsc(USER_ID))
                .thenReturn(List.of(fresh, tombstone));

        ReadingProgress progress = new ReadingProgress();
        setEntityId(progress, 61L);
        progress.setUserId(USER_ID);
        progress.setArticleId(7L);
        progress.setScrollPercent(42);
        when(readingProgressRepository.findByUserId(USER_ID)).thenReturn(List.of(progress));

        ReadingSession session = new ReadingSession();
        setEntityId(session, 71L);
        session.setUserId(USER_ID);
        session.setArticleId(7L);
        session.setStartedAt(Instant.now().minusSeconds(600));
        session.setFinishedAt(Instant.now());
        session.setMinutes(10);
        session.setQuestionsCorrect(2);
        session.setQuestionsTotal(3);
        when(readingSessionRepository.findByUserIdOrderByStartedAtDesc(USER_ID))
                .thenReturn(List.of(session));

        Instant since = Instant.now().minus(60, ChronoUnit.SECONDS);
        SyncDtos.PullResponse delta = service.pull(USER_ID, since);

        assertThat(delta.readingNotes()).hasSize(2);
        assertThat(delta.readingNotes()).anyMatch(row -> row.deleted() == 1);
        assertThat(delta.readingNotes().get(0).aiJson()).contains("translation");
        assertThat(delta.readingProgress()).singleElement().satisfies(row -> {
            assertThat(row.articleId()).isEqualTo(7L);
            assertThat(row.scrollPercent()).isEqualTo(42);
        });
        assertThat(delta.readingSessions()).singleElement().satisfies(row -> {
            assertThat(row.id()).isEqualTo(71L);
            assertThat(row.articleId()).isEqualTo(7L);
            assertThat(row.questionsCorrect()).isEqualTo(2);
        });
    }

    @Test
    void pushReadingNotesCreatesRevivesAndDeletes() {
        when(readingArticleRepository.findById(7L))
                .thenReturn(Optional.of(readingArticle(7L, "Asynchronous Work")));
        when(readingNoteRepository.findAnyIncludingDeleted(
                org.mockito.ArgumentMatchers.eq(USER_ID),
                org.mockito.ArgumentMatchers.eq(7L),
                org.mockito.ArgumentMatchers.eq("SENTENCE"),
                anyString())).thenReturn(Optional.empty());
        when(readingNoteRepository.saveAndFlush(any(ReadingNote.class))).thenAnswer(inv -> {
            ReadingNote saved = inv.getArgument(0);
            if (saved.getId() == null) {
                setEntityId(saved, 55L);
            }
            if (saved.getCreatedAt() == null) {
                saved.setCreatedAt(Instant.now());
            }
            return saved;
        });

        ReadingNote existing = readingNote(66L, 7L);
        existing.setNoteType("PHRASE");
        existing.setDeleted(1);
        when(readingNoteRepository.findAnyIncludingDeleted(
                org.mockito.ArgumentMatchers.eq(USER_ID),
                org.mockito.ArgumentMatchers.eq(7L),
                org.mockito.ArgumentMatchers.eq("PHRASE"),
                anyString())).thenReturn(Optional.of(existing));

        ReadingNote toDelete = readingNote(77L, 7L);
        toDelete.setDeleted(0);
        when(readingNoteRepository.findById(77L)).thenReturn(Optional.of(toDelete));

        SyncDtos.PushReadingNotesResponse response = service.pushReadingNotes(USER_ID,
                new SyncDtos.PushReadingNotesRequest(List.of(
                        new SyncDtos.ReadingNotePushRow(-101L, null, 7L, "SENTENCE",
                                "  A sentence\nfrom the article. ", null, "h-1", "Heading",
                                "my memo", 0),
                        new SyncDtos.ReadingNotePushRow(-102L, null, 7L, "PHRASE",
                                "take advantage of", null, null, null, "复习", 0),
                        new SyncDtos.ReadingNotePushRow(77L, 77L, 7L, "SENTENCE",
                                "old note", null, null, null, null, 1))));

        assertThat(response.results()).hasSize(3);
        SyncDtos.ReadingNotePushResult created = response.results().get(0);
        assertThat(created.localId()).isEqualTo(-101L);
        assertThat(created.removed()).isFalse();
        assertThat(created.note().id()).isEqualTo(55L);
        assertThat(created.note().selectedText()).isEqualTo("A sentence from the article.");
        assertThat(created.note().memo()).isEqualTo("my memo");
        assertThat(created.note().headingText()).isEqualTo("Heading");

        SyncDtos.ReadingNotePushResult revived = response.results().get(1);
        assertThat(revived.note().id()).isEqualTo(66L);
        assertThat(existing.getDeleted()).isZero();
        assertThat(existing.getMemo()).isEqualTo("复习");

        SyncDtos.ReadingNotePushResult deleted = response.results().get(2);
        assertThat(deleted.removed()).isTrue();
        assertThat(toDelete.getDeleted()).isEqualTo(1);
    }

    @Test
    void pushReadingProgressSkipsMissingArticlesAndReturnsCanonicalRows() {
        when(readingArticleRepository.findById(7L))
                .thenReturn(Optional.of(readingArticle(7L, "Asynchronous Work")));
        when(readingArticleRepository.findById(99L)).thenReturn(Optional.empty());
        when(readingProgressRepository.findByUserIdAndArticleId(USER_ID, 7L))
                .thenReturn(Optional.empty());
        when(readingProgressRepository.saveAndFlush(any(ReadingProgress.class))).thenAnswer(inv -> {
            ReadingProgress saved = inv.getArgument(0);
            setEntityId(saved, 61L);
            saved.setScrollPercent(73);
            return saved;
        });

        SyncDtos.PushReadingProgressResponse response = service.pushReadingProgress(USER_ID,
                new SyncDtos.PushReadingProgressRequest(List.of(
                        new SyncDtos.ReadingProgressPushRow(7L, 73),
                        new SyncDtos.ReadingProgressPushRow(99L, 50))));

        assertThat(response.progress()).singleElement().satisfies(row -> {
            assertThat(row.articleId()).isEqualTo(7L);
            assertThat(row.scrollPercent()).isEqualTo(73);
        });
    }

    @Test
    void pushReadingSessionsDelegatesToCompleteAndEchoesServerSession() {
        ReadingSession saved = new ReadingSession();
        setEntityId(saved, 88L);
        saved.setArticleId(7L);
        saved.setStartedAt(Instant.now().minusSeconds(300));
        saved.setFinishedAt(Instant.now());
        saved.setMinutes(5);
        saved.setQuestionsCorrect(1);
        saved.setQuestionsTotal(2);
        when(readingService.completeWithOutcome(
                org.mockito.ArgumentMatchers.eq(USER_ID),
                org.mockito.ArgumentMatchers.eq(7L),
                any(ReadingDtos.CompleteRequest.class)))
                .thenReturn(new ReadingService.CompleteOutcome(
                        new ReadingDtos.CompleteResponse(2, 1, 50.0, "完成阅读，答对 1/2 题。"),
                        saved));

        SyncDtos.PushReadingSessionsResponse response = service.pushReadingSessions(USER_ID,
                new SyncDtos.PushReadingSessionsRequest(List.of(
                        new SyncDtos.PushReadingSessionRequest(-9L, 7L, 5, List.of(
                                new SyncDtos.ReadingAnswerItem(910L, "A"),
                                new SyncDtos.ReadingAnswerItem(911L, "B"))))));

        ArgumentCaptor<ReadingDtos.CompleteRequest> captor =
                ArgumentCaptor.forClass(ReadingDtos.CompleteRequest.class);
        verify(readingService).completeWithOutcome(
                org.mockito.ArgumentMatchers.eq(USER_ID),
                org.mockito.ArgumentMatchers.eq(7L), captor.capture());
        assertThat(captor.getValue().minutes()).isEqualTo(5);
        assertThat(captor.getValue().answers()).hasSize(2);
        assertThat(captor.getValue().answers().get(0).answer()).isEqualTo("A");

        assertThat(response.results()).singleElement().satisfies(result -> {
            assertThat(result.localId()).isEqualTo(-9L);
            assertThat(result.session().id()).isEqualTo(88L);
            assertThat(result.correct()).isEqualTo(1);
            assertThat(result.total()).isEqualTo(2);
            assertThat(result.score()).isEqualTo(50.0);
        });
    }

    @Test
    void pushReadingSessionsWithoutAnswersRecordsReadingOnly() {
        ReadingSession saved = new ReadingSession();
        setEntityId(saved, 89L);
        saved.setArticleId(7L);
        saved.setStartedAt(Instant.now().minusSeconds(300));
        saved.setFinishedAt(Instant.now());
        saved.setMinutes(5);
        saved.setQuestionsCorrect(0);
        saved.setQuestionsTotal(0);
        when(readingService.recordReadingOnly(USER_ID, 7L, 5)).thenReturn(saved);

        SyncDtos.PushReadingSessionsResponse response = service.pushReadingSessions(USER_ID,
                new SyncDtos.PushReadingSessionsRequest(List.of(
                        new SyncDtos.PushReadingSessionRequest(-10L, 7L, 5, List.of()))));

        verify(readingService).recordReadingOnly(USER_ID, 7L, 5);
        assertThat(response.results()).singleElement().satisfies(result -> {
            assertThat(result.localId()).isEqualTo(-10L);
            assertThat(result.session().id()).isEqualTo(89L);
            assertThat(result.session().questionsTotal()).isZero();
            assertThat(result.total()).isZero();
            assertThat(result.score()).isEqualTo(100.0);
        });
    }

    /* ---- fixtures ---- */

    private static ConceptNode conceptNode(Long id, Long parentId, ConceptNodeType type, String name) {
        ConceptNode node = new ConceptNode();
        setEntityId(node, id);
        node.setParentId(parentId);
        node.setNodeType(type);
        node.setName(name);
        node.setPath(parentId == null ? "/" : "/" + parentId + "/");
        node.setDepth(parentId == null ? 0 : 1);
        node.setSortOrder(0);
        return node;
    }

    private static DictionaryWord dictionaryWord(Long id, String word, DictionaryType type) {
        DictionaryWord row = new DictionaryWord();
        setEntityId(row, id);
        row.setEntryId(YoudaoOnlineDictionaryProvider.syntheticId(word));
        row.setWord(word);
        row.setWordLower(word);
        row.setDictionaryType(type);
        row.setDefinitionSource(YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
        row.setLanguage("en");
        row.setDirection(type == DictionaryType.EN_EN ? "en2en" : "en2ch");
        row.setPhoneticsJson("[]");
        row.setSensesJson("[]");
        row.setExamTypesJson("[]");
        row.setWordFormsJson("[]");
        row.setPhrasesJson("[]");
        row.setSynonymsJson("[]");
        return row;
    }

    private static ReadingArticle readingArticle(Long id, String title) {
        ReadingArticle article = new ReadingArticle();
        setEntityId(article, id);
        article.setTitle(title);
        article.setSubtitle("subtitle");
        article.setSourceType(ReadingSourceType.IELTS);
        article.setSummary("summary");
        article.setContentMd("# " + title + "\n\nAsynchronous work means writing things down.");
        article.setWordCount(8);
        article.setCefrLevel("B2");
        article.setTopicsJson("[\"work\"]");
        article.setEstimatedMinutes(3);
        return article;
    }

    private static ReadingNote readingNote(Long id, Long articleId) {
        ReadingNote note = new ReadingNote();
        setEntityId(note, id);
        note.setUserId(USER_ID);
        note.setArticleId(articleId);
        note.setNoteType("SENTENCE");
        note.setSelectedText("A cool sentence.");
        note.setContextText("Context.");
        note.setMemo("memo");
        note.setDeleted(0);
        return note;
    }

    private static ExamPaper paper(Long id, Long userId) {
        ExamPaper paper = new ExamPaper();
        setEntityId(paper, id);
        paper.setUserId(userId);
        paper.setName("Unit test");
        paper.setTag("UNIT");
        paper.setDurationMinutes(60);
        paper.setTotalScore(new BigDecimal("5"));
        return paper;
    }

    private static Question question(Long id, String key) {
        Question question = new Question();
        setEntityId(question, id);
        question.setQuestionKey(key);
        question.setDomain(Question.DOMAIN_EXAM);
        question.setType("MCQ");
        question.setPrompt("Pick one.");
        question.setOptionsJson("[]");
        question.setAnswer("a");
        question.setSource("IMPORT");
        return question;
    }

    /** Tests drive detached entities; the id column is @GeneratedValue only on insert. */
    private static void setEntityId(Object entity, long id) {
        try {
            Field field = entity.getClass().getSuperclass().getDeclaredField("id");
            field.setAccessible(true);
            field.set(entity, id);
            stampUpdated(entity, Instant.now());
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void stampUpdated(Object entity, Instant when) {
        try {
            Field updatedAt = entity.getClass().getSuperclass().getDeclaredField("updatedAt");
            updatedAt.setAccessible(true);
            updatedAt.set(entity, when);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
