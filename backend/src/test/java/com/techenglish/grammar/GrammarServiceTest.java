package com.techenglish.grammar;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.ai.AiDtos;
import com.techenglish.ai.AiGateway;
import com.techenglish.ai.GrammarGenDtos;
import com.techenglish.common.ApiException;
import com.techenglish.identity.LearnerProfileRepository;
import com.techenglish.paper.Paper;
import com.techenglish.paper.PaperItem;
import com.techenglish.paper.PaperItemRepository;
import com.techenglish.paper.PaperRepository;
import com.techenglish.paper.PaperStatus;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionAttempt;
import com.techenglish.question.QuestionAttemptRepository;
import com.techenglish.question.QuestionRepository;
import com.techenglish.reading.ReadingTag;
import com.techenglish.reading.ReadingTagRepository;
import com.techenglish.reading.TagGroup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Paper-based grammar challenge: three fixed papers per topic, exact slot
 * composition, 100-point weighted scoring, staged unlocking and mastery only
 * after all three papers pass. READY papers are immutable.
 */
class GrammarServiceTest {

    private static final long USER = 1L;
    private static final long TOPIC = 1L;

    private final GrammarTopicRepository topicRepository = mock(GrammarTopicRepository.class);
    private final GrammarTopicEdgeRepository edgeRepository = mock(GrammarTopicEdgeRepository.class);
    private final GrammarLessonRepository lessonRepository = mock(GrammarLessonRepository.class);
    private final GrammarProgressRepository progressRepository = mock(GrammarProgressRepository.class);
    private final QuestionAttemptRepository attemptRepository = mock(QuestionAttemptRepository.class);
    private final QuestionRepository questionRepository = mock(QuestionRepository.class);
    private final PaperRepository paperRepository = mock(PaperRepository.class);
    private final PaperItemRepository paperItemRepository = mock(PaperItemRepository.class);
    private final ReadingTagRepository tagRepository = mock(ReadingTagRepository.class);
    private final LearnerProfileRepository profileRepository = mock(LearnerProfileRepository.class);
    private final AiGateway aiGateway = mock(AiGateway.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final TransactionTemplate transactionTemplate = passThroughTransactions();

    private final GrammarTopic topic = topic();
    private final GrammarLesson lesson = lesson();
    private final GrammarProgress progress = new GrammarProgress();
    private final List<Question> questionRows = new ArrayList<>();
    private final List<Paper> paperRows = new ArrayList<>();
    private final List<PaperItem> paperItemRows = new ArrayList<>();
    private final List<QuestionAttempt> attemptRows = new ArrayList<>();
    private final List<ReadingTag> tagRows = new ArrayList<>();
    private long nextQuestionId = 1000L;
    private long nextPaperId = 100L;
    private long nextItemId = 5000L;
    private long nextTagId = 900L;
    private long nextAttemptId = 7000L;

    private final GrammarService service = new GrammarService(topicRepository, edgeRepository,
            lessonRepository, progressRepository, attemptRepository, questionRepository,
            paperRepository, paperItemRepository, tagRepository, profileRepository,
            aiGateway, objectMapper, transactionTemplate);

    private static TransactionTemplate passThroughTransactions() {
        TransactionTemplate template = mock(TransactionTemplate.class);
        when(template.execute(any())).thenAnswer(invocation ->
                ((TransactionCallback<Object>) invocation.getArgument(0)).doInTransaction(null));
        return template;
    }

    private static GrammarTopic topic() {
        GrammarTopic entity = new GrammarTopic();
        entity.setId(TOPIC);
        entity.setSlug("articles");
        entity.setTitle("Articles");
        entity.setWorld("Foundations");
        entity.setWorldOrder(1);
        entity.setCefrLevel("A2");
        entity.setSummary("a / an / the");
        entity.setSortOrder(1);
        return entity;
    }

    private static GrammarLesson lesson() {
        GrammarLesson entity = new GrammarLesson();
        entity.setId(1L);
        entity.setContentMd("rules");
        entity.setExamplesJson("[]");
        entity.setExercisesJson("[]");
        return entity;
    }

    @BeforeEach
    void setUp() {
        progress.setUserId(USER);
        progress.setTopicId(TOPIC);

        tagRows.add(tag(1, "基础卷", "BASIC"));
        tagRows.add(tag(2, "进阶卷", "MEDIUM"));
        tagRows.add(tag(3, "挑战卷", "CHALLENGE"));

        when(topicRepository.findBySlugAndPublishedTrue("articles")).thenReturn(Optional.of(topic));
        when(topicRepository.findByPublishedTrueOrderByWorldOrderAscSortOrderAsc()).thenReturn(List.of(topic));
        when(topicRepository.findById(TOPIC)).thenReturn(Optional.of(topic));
        when(lessonRepository.findByTopicId(TOPIC)).thenReturn(Optional.of(lesson));
        when(edgeRepository.findByDeleted(0)).thenReturn(List.of());
        when(profileRepository.findByUserId(USER)).thenReturn(Optional.empty());
        when(aiGateway.status()).thenReturn(new AiDtos.AiStatusResponse("deepseek", true, "model-x"));

        when(progressRepository.findByUserId(USER)).thenReturn(List.of(progress));
        when(progressRepository.findByUserIdAndTopicId(USER, TOPIC)).thenReturn(Optional.of(progress));
        when(progressRepository.save(any(GrammarProgress.class))).thenAnswer(call -> call.getArgument(0));

        when(attemptRepository.findTop30ByUserIdAndDomainAndTopicIdOrderByIdDesc(
                USER, Question.DOMAIN_GRAMMAR, TOPIC)).thenReturn(List.of());
        when(attemptRepository.findBestPaperScores(USER, Question.DOMAIN_GRAMMAR, TOPIC))
                .thenAnswer(call -> bestScores());
        when(attemptRepository.saveAll(any())).thenAnswer(call -> {
            Iterable<QuestionAttempt> rows = call.getArgument(0);
            for (QuestionAttempt row : rows) {
                if (row.getId() == null) {
                    row.setId(nextAttemptId++);
                }
                attemptRows.add(row);
            }
            return attemptRows;
        });

        when(questionRepository.findByDomainAndTopicIdAndDeletedOrderByIdAsc(
                Question.DOMAIN_GRAMMAR, TOPIC, 0)).thenAnswer(call -> questionRows.stream()
                .filter(row -> row.getDeleted() == 0)
                .sorted(Comparator.comparing(Question::getId))
                .toList());
        when(questionRepository.findAllById(any())).thenAnswer(call -> {
            Iterable<Long> ids = call.getArgument(0);
            Set<Long> wanted = new HashSet<>();
            ids.forEach(wanted::add);
            return questionRows.stream().filter(row -> wanted.contains(row.getId())).toList();
        });
        when(questionRepository.save(any(Question.class))).thenAnswer(call -> {
            Question row = call.getArgument(0);
            if (row.getId() == null) {
                row.setId(nextQuestionId++);
            }
            questionRows.add(row);
            return row;
        });
        when(questionRepository.saveAll(any())).thenAnswer(call -> call.getArgument(0));

        when(paperRepository.findByPaperTypeAndOwnerTypeAndOwnerIdAndDeletedOrderByTierAsc(
                anyString(), anyString(), eq(TOPIC), eq(0))).thenAnswer(call -> paperRows.stream()
                .filter(row -> row.getDeleted() == 0)
                .sorted(Comparator.comparingInt(Paper::getTier))
                .toList());
        when(paperRepository.findById(anyLong())).thenAnswer(call -> paperRows.stream()
                .filter(row -> row.getId().equals(call.getArgument(0)))
                .findFirst());
        when(paperRepository.save(any(Paper.class))).thenAnswer(call -> {
            Paper row = call.getArgument(0);
            if (row.getId() == null) {
                row.setId(nextPaperId++);
            }
            paperRows.removeIf(existing -> existing.getId().equals(row.getId()));
            paperRows.add(row);
            return row;
        });

        when(paperItemRepository.findByPaperIdAndDeletedOrderBySeqNoAsc(anyLong(), eq(0)))
                .thenAnswer(call -> paperItemRows.stream()
                        .filter(row -> row.getPaperId().equals(call.getArgument(0)) && row.getDeleted() == 0)
                        .sorted(Comparator.comparingInt(PaperItem::getSeqNo))
                        .toList());
        when(paperItemRepository.existsByQuestionIdAndDeleted(anyLong(), eq(0)))
                .thenAnswer(call -> paperItemRows.stream()
                        .anyMatch(row -> row.getQuestionId().equals(call.getArgument(0)) && row.getDeleted() == 0));
        when(paperItemRepository.save(any(PaperItem.class))).thenAnswer(call -> {
            PaperItem row = call.getArgument(0);
            if (row.getId() == null) {
                row.setId(nextItemId++);
            }
            paperItemRows.removeIf(existing -> existing.getId().equals(row.getId()));
            paperItemRows.add(row);
            return row;
        });

        when(tagRepository.findByDeletedAndTagGroupOrderBySortOrderAscIdAsc(
                0, TagGroup.PAPER_DIFFICULTY.name())).thenAnswer(call -> tagRows);
        when(tagRepository.findByNameAndDeleted(anyString(), eq(0))).thenReturn(Optional.empty());
        when(tagRepository.findAllById(any())).thenAnswer(call -> {
            Iterable<Long> ids = call.getArgument(0);
            Set<Long> wanted = new HashSet<>();
            ids.forEach(wanted::add);
            return tagRows.stream().filter(tag -> wanted.contains(tag.getId())).toList();
        });
        when(tagRepository.save(any(ReadingTag.class))).thenAnswer(call -> {
            ReadingTag tag = call.getArgument(0);
            if (tag.getId() == null) {
                tag.setId(nextTagId++);
            }
            tagRows.removeIf(existing -> existing.getId().equals(tag.getId()));
            tagRows.add(tag);
            return tag;
        });
    }

    // ------------------------------------------------------------------
    // Shells / list / detail
    // ------------------------------------------------------------------

    @Test
    void createsThreeStagedPapersWithManagedDifficultyTags() {
        GrammarDtos.PaperListResponse response = service.papers(USER, "articles");

        assertThat(response.papers()).hasSize(3);
        assertThat(response.papers()).extracting(GrammarDtos.PaperSummaryDto::tier)
                .containsExactly(1, 2, 3);
        assertThat(response.papers()).extracting(GrammarDtos.PaperSummaryDto::title)
                .containsExactly("基础卷", "进阶卷", "挑战卷");
        assertThat(response.papers().get(0).unlocked()).isTrue();
        assertThat(response.papers().get(1).unlocked()).isFalse();
        assertThat(response.papers().get(2).unlocked()).isFalse();
        assertThat(response.papers().get(1).lockedReason()).contains("基础卷");
        assertThat(response.papers()).allMatch(paper -> paper.targetQuestionCount() == 12);
        assertThat(response.aiConfigured()).isTrue();
    }

    @Test
    void seedFallbackIsA100PointBasicPaperWhenAiIsUnavailable() {
        when(aiGateway.status()).thenReturn(new AiDtos.AiStatusResponse("mock", true, "mock"));
        seedRows();

        GrammarDtos.PaperListResponse response = service.papers(USER, "articles");
        GrammarDtos.PaperSummaryDto basic = response.papers().get(0);

        assertThat(basic.status()).isEqualTo(PaperStatus.READY.name());
        assertThat(basic.source()).isEqualTo(Paper.SOURCE_SEED);
        assertThat(basic.questionCount()).isEqualTo(3);
        assertThat(basic.targetQuestionCount()).isEqualTo(3);
        assertThat(response.papers().get(1).status()).isEqualTo(PaperStatus.PENDING.name());
        assertThat(paperItemRows).hasSize(3);
        assertThat(paperItemRows).extracting(PaperItem::getPoints)
                .containsExactlyInAnyOrder(34, 33, 33);
        assertThat(paperItemRows.stream().mapToInt(PaperItem::getPoints).sum()).isEqualTo(100);
    }

    @Test
    void paperDetailReturnsFixedItemsWithPointsAndNoAnswers() {
        when(aiGateway.status()).thenReturn(new AiDtos.AiStatusResponse("mock", true, "mock"));
        seedRows();
        service.papers(USER, "articles");

        GrammarDtos.PaperDetailResponse detail = service.paper(USER, paperByTier(1).getId());

        assertThat(detail.paper().status()).isEqualTo(PaperStatus.READY.name());
        assertThat(detail.exercises()).hasSize(3);
        assertThat(detail.exercises()).extracting(GrammarDtos.PaperExerciseDto::points)
                .containsExactlyInAnyOrder(34, 33, 33);
        assertThat(detail.exercises()).allMatch(exercise -> exercise.difficulty().equals("BASIC"));
        assertThat(detail.exercises()).extracting(GrammarDtos.PaperExerciseDto::id)
                .doesNotContainNull();
    }

    // ------------------------------------------------------------------
    // Generation
    // ------------------------------------------------------------------

    @Test
    void generationFillsExactSlotsAndMakesThePaperReadyAt100Points() {
        service.papers(USER, "articles");
        long paperId = paperByTier(1).getId();

        when(aiGateway.generateGrammarExercises(eq(USER), anyMap()))
                .thenReturn(new GrammarGenDtos.ExerciseGenResponse("deepseek", "model-x",
                        "exercise-gen-v3", firstBatch()))
                .thenReturn(new GrammarGenDtos.ExerciseGenResponse("deepseek", "model-x",
                        "exercise-gen-v3", secondBatch()));

        GrammarDtos.PaperGenerateResponse first = service.generatePaper(USER, paperId);
        assertThat(first.status()).isEqualTo(PaperStatus.PARTIAL.name());
        assertThat(first.questionCount()).isEqualTo(6);

        GrammarDtos.PaperGenerateResponse second = service.generatePaper(USER, paperId);
        assertThat(second.status()).isEqualTo(PaperStatus.READY.name());
        assertThat(second.questionCount()).isEqualTo(12);

        Paper paper = paperByTier(1);
        assertThat(paper.getStatus()).isEqualTo(PaperStatus.READY.name());
        assertThat(paper.getQuestionCount()).isEqualTo(12);
        assertThat(paper.getBasicCount()).isEqualTo(8);
        assertThat(paper.getMediumCount()).isEqualTo(4);
        assertThat(paper.getComplexCount()).isZero();
        assertThat(paper.getHardWordCount()).isGreaterThanOrEqualTo(1);

        List<PaperItem> items = paperItemRows.stream()
                .filter(item -> item.getPaperId().equals(paperId))
                .toList();
        assertThat(items).hasSize(12);
        assertThat(items.stream().mapToInt(PaperItem::getPoints).sum()).isEqualTo(100);
        Map<String, Integer> pointsByType = pointsByType(items);
        assertThat(pointsByType).containsEntry("MCQ", 6)
                .containsEntry("TRANSFORM", 9)
                .containsEntry("TRANSLATE", 12)
                .containsEntry("PRODUCE", 16);

        // Fixed content: a READY paper never calls the model again and never changes items.
        List<Long> itemIds = items.stream().map(PaperItem::getId).toList();
        GrammarDtos.PaperGenerateResponse third = service.generatePaper(USER, paperId);
        assertThat(third.status()).isEqualTo(PaperStatus.READY.name());
        assertThat(third.added()).isZero();
        assertThat(paperItemRows.stream().filter(item -> item.getPaperId().equals(paperId))
                .map(PaperItem::getId).toList()).isEqualTo(itemIds);
        verify(aiGateway, times(2)).generateGrammarExercises(eq(USER), anyMap());
    }

    @Test
    void readyPaperDetailIsStableAcrossReads() {
        when(aiGateway.status()).thenReturn(new AiDtos.AiStatusResponse("mock", true, "mock"));
        seedRows();
        service.papers(USER, "articles");
        long paperId = paperByTier(1).getId();

        List<String> first = service.paper(USER, paperId).exercises().stream()
                .map(GrammarDtos.PaperExerciseDto::id).toList();
        List<String> second = service.paper(USER, paperId).exercises().stream()
                .map(GrammarDtos.PaperExerciseDto::id).toList();

        assertThat(second).isEqualTo(first);
    }

    // ------------------------------------------------------------------
    // Submission / scoring / unlocking / mastery
    // ------------------------------------------------------------------

    @Test
    void submissionUsesWeightedPointsAndUnlocksTheNextPaperAt80() {
        when(aiGateway.status()).thenReturn(new AiDtos.AiStatusResponse("mock", true, "mock"));
        seedRows();
        service.papers(USER, "articles");
        long paperId = paperByTier(1).getId();
        List<String> ids = exerciseIds(paperId);

        GrammarDtos.PaperAttemptsResponse passed = service.submitPaper(USER, paperId,
                answers(ids, "a"));

        assertThat(passed.paperScore()).isEqualTo(100);
        assertThat(passed.passed()).isTrue();
        assertThat(passed.bestScore()).isEqualTo(100);
        assertThat(passed.mastery()).isEqualTo(33.3);
        assertThat(passed.status()).isEqualTo(GrammarStatus.IN_PROGRESS.name());
        assertThat(passed.allPapersPassed()).isFalse();
        assertThat(passed.nextPaperId()).isEqualTo(paperByTier(2).getId());
        assertThat(passed.nextPaperTitle()).isEqualTo("进阶卷");
        assertThat(attemptRows).hasSize(3);
        assertThat(attemptRows).allMatch(row -> row.getPaperId().equals(paperId));
        assertThat(attemptRows).allMatch(row -> row.getMode().equals("PAPER"));
        assertThat(attemptRows).allMatch(row -> row.getPaperScore().compareTo(BigDecimal.valueOf(100)) == 0);

        // Retaking with one wrong answer keeps the best score, and the next tier stays unlocked.
        List<GrammarDtos.AttemptAnswer> retake = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            retake.add(new GrammarDtos.AttemptAnswer(ids.get(i), i == 1 ? "wrong" : "a"));
        }
        GrammarDtos.PaperAttemptsResponse lower = service.submitPaper(USER, paperId,
                new GrammarDtos.AttemptsRequest(retake));

        assertThat(lower.paperScore()).isEqualTo(67);
        assertThat(lower.bestScore()).isEqualTo(100);
        assertThat(lower.mastery()).isEqualTo(33.3);
        assertThat(service.papers(USER, "articles").papers().get(1).unlocked()).isTrue();
    }

    @Test
    void topicIsMasteredOnlyAfterAllThreePapersPass() {
        when(aiGateway.status()).thenReturn(new AiDtos.AiStatusResponse("mock", true, "mock"));
        seedRows();
        service.papers(USER, "articles");
        // Pretend the two harder papers were already passed; the basic paper is the last one.
        attemptRows.add(attempt(paperByTier(2).getId(), 100));
        attemptRows.add(attempt(paperByTier(3).getId(), 100));

        GrammarDtos.PaperAttemptsResponse response = service.submitPaper(USER, paperByTier(1).getId(),
                answers(exerciseIds(paperByTier(1).getId()), "a"));

        assertThat(response.passed()).isTrue();
        assertThat(response.allPapersPassed()).isTrue();
        assertThat(response.mastery()).isEqualTo(100);
        assertThat(response.status()).isEqualTo(GrammarStatus.MASTERED.name());
        assertThat(progress.getStatus()).isEqualTo(GrammarStatus.MASTERED);
        assertThat(progress.getMasteryScore()).isEqualByComparingTo(BigDecimal.valueOf(100));
    }

    @Test
    void masteredTopicStaysMasteredAndAllPapersStayOpen() {
        progress.setStatus(GrammarStatus.MASTERED);
        progress.setMasteryScore(BigDecimal.valueOf(100));
        when(aiGateway.status()).thenReturn(new AiDtos.AiStatusResponse("mock", true, "mock"));
        seedRows();
        service.papers(USER, "articles");
        long paperId = paperByTier(1).getId();

        assertThat(service.papers(USER, "articles").papers()).allMatch(GrammarDtos.PaperSummaryDto::unlocked);

        GrammarDtos.PaperAttemptsResponse failed = service.submitPaper(USER, paperId,
                answers(exerciseIds(paperId), "wrong"));

        assertThat(failed.paperScore()).isZero();
        assertThat(failed.passed()).isFalse();
        assertThat(failed.mastery()).isEqualTo(100);
        assertThat(failed.status()).isEqualTo(GrammarStatus.MASTERED.name());
        assertThat(progress.getMasteryScore()).isEqualByComparingTo(BigDecimal.valueOf(100));
    }

    @Test
    void lockedPaperIsRejected() {
        service.papers(USER, "articles");
        long lockedId = paperByTier(2).getId();

        ApiException error = catchThrowableOfType(
                () -> service.paper(USER, lockedId), ApiException.class);

        assertThat(error).isNotNull();
        assertThat(error.getCode()).isEqualTo("PAPER_LOCKED");
        assertThat(error.getMessage()).contains("基础卷");
    }

    // ------------------------------------------------------------------
    // Reset guard
    // ------------------------------------------------------------------

    @Test
    void resetKeepsAiQuestionsBakedIntoAPaper() {
        Question referenced = aiQuestion("ai-referenced", 300L);
        Question unused = aiQuestion("ai-unused", 301L);
        questionRows.add(referenced);
        questionRows.add(unused);
        Paper paper = paperByTierOrCreate(1);
        PaperItem item = new PaperItem();
        item.setId(9000L);
        item.setPaperId(paper.getId());
        item.setQuestionId(referenced.getId());
        item.setSeqNo(1);
        item.setPoints(10);
        item.setDifficulty("BASIC");
        item.setHardWordsJson("[]");
        paperItemRows.add(item);

        GrammarDtos.ResetQuestionsResponse response = service.resetAiQuestions(USER, "articles");

        assertThat(response.deleted()).isEqualTo(1);
        assertThat(unused.getDeleted()).isEqualTo(1);
        assertThat(referenced.getDeleted()).isZero();
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    private void seedRows() {
        for (int i = 1; i <= 3; i++) {
            Question row = new Question();
            row.setId(200L + i);
            row.setQuestionKey("seed-" + i);
            row.setDomain(Question.DOMAIN_GRAMMAR);
            row.setTopicId(TOPIC);
            row.setPool("PRACTICE");
            row.setType("MCQ");
            row.setLevel(1);
            row.setPrompt("Seed question " + i);
            row.setOptionsJson("[\"a\",\"b\"]");
            row.setAnswer("a");
            row.setExplanation("seed");
            row.setOptionNotesJson("[]");
            row.setSource("SEED");
            questionRows.add(row);
        }
    }

    private ReadingTag tag(long id, String name, String code) {
        ReadingTag tag = new ReadingTag();
        tag.setId(id);
        tag.setName(name);
        tag.setTagCode(code);
        tag.setTagGroup(TagGroup.PAPER_DIFFICULTY.name());
        tag.setSortOrder((int) id * 10);
        tag.setEnableStatus(0);
        return tag;
    }

    private Question aiQuestion(String key, long id) {
        Question row = new Question();
        row.setId(id);
        row.setQuestionKey(key);
        row.setDomain(Question.DOMAIN_GRAMMAR);
        row.setTopicId(TOPIC);
        row.setPool("PAPER");
        row.setType("MCQ");
        row.setLevel(1);
        row.setPrompt("AI question " + key);
        row.setOptionsJson("[\"a\",\"b\",\"c\",\"d\"]");
        row.setAnswer("a");
        row.setExplanation("ai");
        row.setOptionNotesJson("[]");
        row.setSource("AI");
        return row;
    }

    private Paper paperByTier(int tier) {
        return paperRows.stream().filter(row -> row.getTier() == tier).findFirst().orElseThrow();
    }

    private Paper paperByTierOrCreate(int tier) {
        Optional<Paper> existing = paperRows.stream().filter(row -> row.getTier() == tier).findFirst();
        if (existing.isPresent()) {
            return existing.get();
        }
        Paper paper = new Paper();
        paper.setId(nextPaperId++);
        paper.setPaperType(Paper.TYPE_GRAMMAR_CHALLENGE);
        paper.setOwnerType(Paper.OWNER_GRAMMAR_TOPIC);
        paper.setOwnerId(TOPIC);
        paper.setTitle("基础卷");
        paper.setTier(tier);
        paper.setDifficultyTagId(tagRows.get(0).getId());
        paper.setTargetQuestionCount(12);
        paper.setStatus(PaperStatus.PENDING.name());
        paper.setSource(Paper.SOURCE_AI);
        paperRows.add(paper);
        return paper;
    }

    private List<String> exerciseIds(long paperId) {
        return service.paper(USER, paperId).exercises().stream()
                .map(GrammarDtos.PaperExerciseDto::id)
                .toList();
    }

    private GrammarDtos.AttemptsRequest answers(List<String> ids, String answer) {
        return new GrammarDtos.AttemptsRequest(ids.stream()
                .map(id -> new GrammarDtos.AttemptAnswer(id, answer))
                .toList());
    }

    private QuestionAttempt attempt(long paperId, int score) {
        QuestionAttempt row = new QuestionAttempt();
        row.setUserId(USER);
        row.setDomain(Question.DOMAIN_GRAMMAR);
        row.setTopicId(TOPIC);
        row.setQuestionKey("prior-" + paperId);
        row.setMode("PAPER");
        row.setAnswer("a");
        row.setCorrect(true);
        row.setPaperId(paperId);
        row.setPaperScore(BigDecimal.valueOf(score));
        return row;
    }

    private List<QuestionAttemptRepository.PaperBestScore> bestScores() {
        Map<Long, BigDecimal> best = new HashMap<>();
        for (QuestionAttempt row : attemptRows) {
            if (row.getPaperId() != null && row.getPaperScore() != null) {
                best.merge(row.getPaperId(), row.getPaperScore(), BigDecimal::max);
            }
        }
        List<QuestionAttemptRepository.PaperBestScore> result = new ArrayList<>();
        for (Map.Entry<Long, BigDecimal> entry : best.entrySet()) {
            result.add(new BestScore(entry.getKey(), entry.getValue()));
        }
        return result;
    }

    private Map<String, Integer> pointsByType(List<PaperItem> items) {
        Map<Long, Question> byId = questionRows.stream()
                .collect(Collectors.toMap(Question::getId, row -> row));
        Map<String, Integer> points = new HashMap<>();
        for (PaperItem item : items) {
            Question question = byId.get(item.getQuestionId());
            points.put(question == null ? "MCQ" : question.getType(), item.getPoints());
        }
        return points;
    }

    private List<GrammarGenDtos.GenExercise> firstBatch() {
        return List.of(
                mcq("Basic Q1: deploy the service.", 1, "deploy"),
                mcq("Basic Q2: review the patch.", 1),
                mcq("Basic Q3: run the tests.", 1),
                mcq("Basic Q4: check the logs.", 1),
                mcq("Medium Q1: the deploy failed during the incident.", 3, "incident"),
                mcq("Medium Q2: the service was restarted by the operator.", 3)
        );
    }

    private List<GrammarGenDtos.GenExercise> secondBatch() {
        return List.of(
                open("Rewrite in the passive voice: The engineer throttled the endpoint.", 1, "TRANSFORM",
                        "The endpoint was throttled by the engineer.", "throttled"),
                open("Rewrite with a relative clause: The service crashed. It handled payments.", 1, "TRANSFORM",
                        "The service that handled payments crashed."),
                open("Rewrite in the passive voice: The team deployed the patch during the incident.", 3, "TRANSFORM",
                        "The patch was deployed by the team during the incident.", "incident"),
                open("Rewrite with a relative clause: The cache expired. It stored sessions.", 3, "TRANSFORM",
                        "The cache that stored sessions expired."),
                open("翻译：这次部署把延迟降到了 50 毫秒。", 1, "TRANSLATE",
                        "This deployment reduced latency to 50 milliseconds.", "deployment"),
                open("用现在完成时造句：already / migrate", 1, "PRODUCE",
                        "We have already migrated the database.")
        );
    }

    private GrammarGenDtos.GenExercise mcq(String prompt, int level, String... hardWords) {
        return new GrammarGenDtos.GenExercise(level, "MCQ", "recognize", prompt,
                List.of("a", "b", "c", "d"), "a", "因为规则", List.of("x", "x", "x", "x"),
                List.of(hardWords));
    }

    private GrammarGenDtos.GenExercise open(String prompt, int level, String type, String answer,
                                            String... hardWords) {
        return new GrammarGenDtos.GenExercise(level, type, "use", prompt,
                List.of(), answer, "因为规则", List.of(), List.of(hardWords));
    }

    private record BestScore(Long paperId, BigDecimal score)
            implements QuestionAttemptRepository.PaperBestScore {
        @Override
        public Long getPaperId() {
            return paperId;
        }

        @Override
        public BigDecimal getScore() {
            return score;
        }
    }
}
