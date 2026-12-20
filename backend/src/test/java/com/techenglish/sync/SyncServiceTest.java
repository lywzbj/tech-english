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

    private final SyncService service = new SyncService(conceptNodeRepository, paperRepository,
            paperQuestionRepository, questionRepository, attemptRepository, attemptQuestionRepository,
            wordTagRepository, wordTagLinkRepository, dictionaryWordRepository, gradingService,
            paperService, authService, dictionaryProperties);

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
        assertThat(pull.profile()).isNotNull();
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
