package com.techenglish.concept.exercise;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.ai.AiDtos;
import com.techenglish.ai.AiGateway;
import com.techenglish.ai.ConceptGenDtos;
import com.techenglish.ai.GrammarGenDtos;
import com.techenglish.common.ApiException;
import com.techenglish.concept.ConceptNode;
import com.techenglish.concept.ConceptNodeRepository;
import com.techenglish.concept.ConceptNodeType;
import com.techenglish.identity.LearnerProfile;
import com.techenglish.identity.LearnerProfileRepository;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionAttempt;
import com.techenglish.question.QuestionAttemptRepository;
import com.techenglish.question.QuestionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConceptExerciseServiceTest {

    private final ConceptNodeRepository nodeRepository = mock(ConceptNodeRepository.class);
    private final ConceptExerciseSetRepository setRepository = mock(ConceptExerciseSetRepository.class);
    private final ConceptExerciseAttemptRepository attemptRecordRepository =
            mock(ConceptExerciseAttemptRepository.class);
    private final QuestionRepository questionRepository = mock(QuestionRepository.class);
    private final QuestionAttemptRepository attemptRepository = mock(QuestionAttemptRepository.class);
    private final LearnerProfileRepository profileRepository = mock(LearnerProfileRepository.class);
    private final AiGateway aiGateway = mock(AiGateway.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    private final AtomicReference<ConceptExerciseSet> savedSet = new AtomicReference<>();
    private final AtomicReference<List<Question>> savedQuestions = new AtomicReference<>();

    private final TransactionTemplate transactionTemplate = passThroughTransactions();
    private final ConceptExerciseService service = new ConceptExerciseService(
            nodeRepository, setRepository, attemptRecordRepository, questionRepository,
            attemptRepository, profileRepository, aiGateway, objectMapper, transactionTemplate);

    @BeforeEach
    void setUp() {
        when(setRepository.save(any())).thenAnswer(invocation -> {
            ConceptExerciseSet set = invocation.getArgument(0);
            if (set.getId() == null) {
                set.setId(42L);
            }
            savedSet.set(set);
            return set;
        });
        when(questionRepository.saveAll(any())).thenAnswer(invocation -> {
            List<Question> rows = new ArrayList<>(invocation.getArgument(0));
            savedQuestions.set(rows);
            return rows;
        });
        when(setRepository.findByIdAndUserId(42L, 1L))
                .thenAnswer(invocation -> Optional.ofNullable(savedSet.get()));
        when(questionRepository.findByConceptSetIdAndDeletedOrderBySortOrderAsc(42L, 0))
                .thenAnswer(invocation -> savedQuestions.get() == null ? List.of() : savedQuestions.get());
    }

    @Test
    void difficultyMatrixAddsUpToTheAdvertisedCounts() {
        assertThat(ConceptExerciseDifficulty.BEGINNER.getTotalQuestions()).isEqualTo(10);
        assertThat(ConceptExerciseDifficulty.BEGINNER.getMaxScore()).isEqualTo(19);
        assertThat(ConceptExerciseDifficulty.INTERMEDIATE.getTotalQuestions()).isEqualTo(15);
        assertThat(ConceptExerciseDifficulty.INTERMEDIATE.getMaxScore()).isEqualTo(24);
        assertThat(ConceptExerciseDifficulty.UPPER_INTERMEDIATE.getTotalQuestions()).isEqualTo(20);
        assertThat(ConceptExerciseDifficulty.UPPER_INTERMEDIATE.getMaxScore()).isEqualTo(38);
        assertThat(ConceptExerciseDifficulty.ADVANCED.getTotalQuestions()).isEqualTo(25);
        assertThat(ConceptExerciseDifficulty.ADVANCED.getMaxScore()).isEqualTo(43);
        assertThat(ConceptExerciseDifficulty.ULTIMATE.getTotalQuestions()).isEqualTo(25);
        assertThat(ConceptExerciseDifficulty.ULTIMATE.getMaxScore()).isEqualTo(52);
        assertThat(ConceptExerciseDifficulty.recommendedFor("B2"))
                .isEqualTo(ConceptExerciseDifficulty.UPPER_INTERMEDIATE);
    }

    @Test
    void setupRejectsDirectoryNodes() {
        when(nodeRepository.findById(12L)).thenReturn(Optional.of(node(12L, ConceptNodeType.DIRECTORY)));

        assertThatThrownBy(() -> service.setup(1L, 12L))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("CONCEPT_NOT_KNOWLEDGE"));
    }

    @Test
    void generationIsRefusedInMockMode() {
        when(nodeRepository.findById(12L)).thenReturn(Optional.of(node(12L, ConceptNodeType.KNOWLEDGE)));
        when(aiGateway.status()).thenReturn(new AiDtos.AiStatusResponse("mock", true, "deepseek-flash"));

        assertThatThrownBy(() -> service.generate(1L, 12L, "BEGINNER"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("AI_NOT_CONFIGURED"));
        verify(setRepository, never()).save(any());
    }

    @Test
    void generateSavesTenTopLevelQuestionsWithCompositePassages() {
        when(nodeRepository.findById(12L)).thenReturn(Optional.of(node(12L, ConceptNodeType.KNOWLEDGE)));
        when(profileRepository.findByUserId(1L)).thenReturn(Optional.of(profile("B1")));
        when(setRepository.findTop2ByUserIdAndConceptNodeIdOrderByCreatedAtDesc(1L, 12L))
                .thenReturn(List.of());
        when(aiGateway.status()).thenReturn(new AiDtos.AiStatusResponse("deepseek", true, "deepseek-flash"));
        when(aiGateway.generateConceptExercises(eq(1L), any())).thenAnswer(invocation -> {
            Map<String, String> vars = invocation.getArgument(1);
            return switch (vars.get("section")) {
                case "OBJECTIVE" -> response(objectiveItems());
                case "CLOZE" -> response(List.of(clozeItem("CLOZE", 6)));
                case "READING" -> response(List.of(readingItem("READING", 5)));
                default -> response(List.of());
            };
        });

        ConceptExerciseDtos.SetDetail detail = service.generate(1L, 12L, "BEGINNER");

        assertThat(detail.totalQuestions()).isEqualTo(10);
        assertThat(detail.maxScore()).isEqualTo(19);
        assertThat(detail.questions()).allSatisfy(q -> assertThat(q.options()).isNotNull());

        ConceptExerciseSet set = savedSet.get();
        assertThat(set.getTotalQuestions()).isEqualTo(10);
        assertThat(set.getMaxScore()).isEqualTo(19);
        assertThat(set.getLearnerLevel()).isEqualTo("B1");
        assertThat(set.getDifficulty()).isEqualTo(ConceptExerciseDifficulty.BEGINNER);

        List<Question> rows = savedQuestions.get();
        assertThat(rows).hasSize(10);
        assertThat(rows).extracting(Question::getType)
                .containsExactly("MCQ", "MCQ", "MCQ", "MCQ", "MCQ",
                        "TRUE_FALSE", "TRUE_FALSE", "PRODUCE", "CLOZE", "READING");
        assertThat(rows).allSatisfy(q -> {
            assertThat(q.getDomain()).isEqualTo(Question.DOMAIN_CONCEPT);
            assertThat(q.getConceptSetId()).isEqualTo(42L);
            assertThat(q.getSource()).isEqualTo("AI");
        });

        Question cloze = rows.get(8);
        assertThat(cloze.getMaterial()).contains("___1___");
        assertThat(cloze.getSubQuestionsJson()).contains("\"stem\":\"1\"");
        assertThat(cloze.getAnswer()).contains("option a").contains("option b");

        Question reading = rows.get(9);
        assertThat(reading.getSubQuestionsJson())
                .contains("\"stem\":\"What does the passage say about point 1?\"");
    }

    @Test
    void generationFailsWithoutSavingWhenReadingSubQuestionsHaveNoStem() {
        when(nodeRepository.findById(12L)).thenReturn(Optional.of(node(12L, ConceptNodeType.KNOWLEDGE)));
        when(profileRepository.findByUserId(1L)).thenReturn(Optional.of(profile("B1")));
        when(setRepository.findTop2ByUserIdAndConceptNodeIdOrderByCreatedAtDesc(1L, 12L))
                .thenReturn(List.of());
        when(aiGateway.status()).thenReturn(new AiDtos.AiStatusResponse("deepseek", true, "deepseek-flash"));
        when(aiGateway.generateConceptExercises(eq(1L), any())).thenAnswer(invocation -> {
            Map<String, String> vars = invocation.getArgument(1);
            return switch (vars.get("section")) {
                case "OBJECTIVE" -> response(objectiveItems());
                case "CLOZE" -> response(List.of(clozeItem("CLOZE", 6)));
                case "READING" -> response(List.of(readingItem("READING", 5, false)));
                default -> response(List.of());
            };
        });

        assertThatThrownBy(() -> service.generate(1L, 12L, "BEGINNER"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getMessage()).contains("不达标"));
        verify(setRepository, never()).save(any());
        verify(questionRepository, never()).saveAll(any());
    }

    @Test
    void generationFailsWithoutSavingWhenAiReturnsTooFewItems() {
        when(nodeRepository.findById(12L)).thenReturn(Optional.of(node(12L, ConceptNodeType.KNOWLEDGE)));
        when(profileRepository.findByUserId(1L)).thenReturn(Optional.of(profile("B1")));
        when(setRepository.findTop2ByUserIdAndConceptNodeIdOrderByCreatedAtDesc(1L, 12L))
                .thenReturn(List.of());
        when(aiGateway.status()).thenReturn(new AiDtos.AiStatusResponse("deepseek", true, "deepseek-flash"));
        when(aiGateway.generateConceptExercises(eq(1L), any()))
                .thenReturn(response(List.of(mcq("Only one", "a"))));

        assertThatThrownBy(() -> service.generate(1L, 12L, "BEGINNER"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getMessage()).contains("不达标"));
        verify(setRepository, never()).save(any());
        verify(questionRepository, never()).saveAll(any());
    }

    @Test
    void submitScoresChoiceCompositeAndOpenItems() throws Exception {
        ConceptExerciseSet set = set(7L, 5);
        when(setRepository.findByIdAndUserId(7L, 1L)).thenReturn(Optional.of(set));
        when(nodeRepository.findById(12L)).thenReturn(Optional.of(node(12L, ConceptNodeType.KNOWLEDGE)));
        List<Question> questions = List.of(
                mcqQuestion(1, "option b"),
                trueFalseQuestion(2, "TRUE"),
                clozeQuestion(3),
                openQuestion(4));
        when(questionRepository.findByConceptSetIdAndDeletedOrderBySortOrderAsc(7L, 0))
                .thenReturn(questions);
        when(aiGateway.judgeGrammarAnswers(eq(1L), any()))
                .thenReturn(new GrammarGenDtos.JudgePayload(List.of(
                        new GrammarGenDtos.JudgeVerdict(3, true, "结构正确，时态也对。"))));
        when(attemptRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(attemptRecordRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ConceptExerciseDtos.SubmitResponse response = service.submit(1L, 7L,
                new ConceptExerciseDtos.SubmitRequest(List.of(
                        new ConceptExerciseDtos.AnswerItem(0, "option b"),
                        new ConceptExerciseDtos.AnswerItem(1, "FALSE"),
                        new ConceptExerciseDtos.AnswerItem(2, "[\"option a\",\"option d\"]"),
                        new ConceptExerciseDtos.AnswerItem(3, "If I were you, I would retry."))));

        assertThat(response.score()).isEqualTo(3);
        assertThat(response.maxScore()).isEqualTo(5);
        assertThat(response.percent()).isEqualTo(60);
        assertThat(response.correctQuestions()).isEqualTo(2);
        assertThat(response.warning()).isNull();
        assertThat(response.results()).hasSize(4);

        ConceptExerciseDtos.ResultItem composite = response.results().get(2);
        assertThat(composite.correct()).isFalse();
        assertThat(composite.score()).isEqualTo(1);
        assertThat(composite.maxScore()).isEqualTo(2);
        assertThat(composite.subResults()).hasSize(2);
        assertThat(composite.subResults().get(1).correct()).isFalse();

        ConceptExerciseDtos.ResultItem open = response.results().get(3);
        assertThat(open.judgedBy()).isEqualTo("AI");
        assertThat(open.correct()).isTrue();
        assertThat(open.feedback()).contains("结构正确");

        assertThat(set.getAttemptCount()).isEqualTo(1);
        assertThat(set.getBestScore()).isEqualTo(3);
        assertThat(set.getLastAttemptAt()).isNotNull();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<QuestionAttempt>> ledger = ArgumentCaptor.forClass(List.class);
        verify(attemptRepository).saveAll(ledger.capture());
        assertThat(ledger.getValue()).hasSize(4);
        assertThat(ledger.getValue()).allSatisfy(row -> {
            assertThat(row.getUserId()).isEqualTo(1L);
            assertThat(row.getDomain()).isEqualTo(Question.DOMAIN_CONCEPT);
        });

        ArgumentCaptor<ConceptExerciseAttempt> snapshot =
                ArgumentCaptor.forClass(ConceptExerciseAttempt.class);
        verify(attemptRecordRepository).save(snapshot.capture());
        assertThat(snapshot.getValue().getSetId()).isEqualTo(7L);
        assertThat(snapshot.getValue().getScore()).isEqualTo(3);
        assertThat(snapshot.getValue().getMaxScore()).isEqualTo(5);
        assertThat(snapshot.getValue().getPercent()).isEqualTo(60);
        assertThat(snapshot.getValue().getResultsJson()).contains("\"subPoint\":\"虚拟语气\"");
    }

    @Test
    void submitDegradesOpenItemsWhenAiJudgingFails() {
        ConceptExerciseSet set = set(7L, 2);
        when(setRepository.findByIdAndUserId(7L, 1L)).thenReturn(Optional.of(set));
        when(nodeRepository.findById(12L)).thenReturn(Optional.of(node(12L, ConceptNodeType.KNOWLEDGE)));
        when(questionRepository.findByConceptSetIdAndDeletedOrderBySortOrderAsc(7L, 0))
                .thenReturn(List.of(openQuestion(1)));
        when(aiGateway.judgeGrammarAnswers(eq(1L), any()))
                .thenThrow(ApiException.unavailable("AI 批改失败，请稍后重试"));
        when(attemptRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ConceptExerciseDtos.SubmitResponse response = service.submit(1L, 7L,
                new ConceptExerciseDtos.SubmitRequest(List.of(
                        new ConceptExerciseDtos.AnswerItem(0, "If I were you, I would retry."))));

        assertThat(response.score()).isZero();
        assertThat(response.warning()).contains("AI 判分暂不可用");
        assertThat(response.results().get(0).correct()).isFalse();
        assertThat(response.results().get(0).feedback()).contains("参考答案");
    }

    @Test
    void detailIsScopedToTheOwner() {
        when(setRepository.findByIdAndUserId(7L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.detail(1L, 7L))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("CONCEPT_EXERCISE_NOT_FOUND"));
    }

    @Test
    void setupExposesPerSubPointAccuracyAndWeakFlag() {
        when(nodeRepository.findById(12L)).thenReturn(Optional.of(node(12L, ConceptNodeType.KNOWLEDGE)));
        when(aiGateway.status()).thenReturn(new AiDtos.AiStatusResponse("deepseek", true, "deepseek-flash"));
        when(profileRepository.findByUserId(1L)).thenReturn(Optional.of(profile("B1")));
        when(setRepository.findByUserIdAndConceptNodeIdOrderByCreatedAtDesc(1L, 12L))
                .thenReturn(List.of(set(7L, 5)));
        when(attemptRepository.conceptSubPointStats(eq(1L), eq(Question.DOMAIN_CONCEPT), any()))
                .thenReturn(List.<Object[]>of(new Object[]{"虚拟语气", 4L, 3L}));
        when(attemptRecordRepository.countBySetIds(eq(1L), any()))
                .thenReturn(List.<Object[]>of(new Object[]{7L, 3L}));

        ConceptExerciseDtos.SetupResponse setup = service.setup(1L, 12L);

        assertThat(setup.subPoints()).hasSize(1);
        ConceptExerciseDtos.SubPointStatDto stat = setup.subPoints().get(0);
        assertThat(stat.label()).isEqualTo("虚拟语气");
        assertThat(stat.attempts()).isEqualTo(4);
        assertThat(stat.correct()).isEqualTo(1);
        assertThat(stat.accuracy()).isEqualTo(25);
        assertThat(stat.weak()).isTrue();
        assertThat(setup.sets()).hasSize(1);
        assertThat(setup.sets().get(0).historyCount()).isEqualTo(3);
    }

    @Test
    void generationPromptCarriesWeakSubPointWeight() {
        ConceptNode node = node(12L, ConceptNodeType.KNOWLEDGE);
        node.setContentMd("""
                # 虚拟语气

                ## 一、虚拟语气
                If I were you, I would ...

                ## 二、条件句
                If I had known, I would have ...
                """);
        when(nodeRepository.findById(12L)).thenReturn(Optional.of(node));
        when(profileRepository.findByUserId(1L)).thenReturn(Optional.of(profile("B1")));
        when(setRepository.findTop2ByUserIdAndConceptNodeIdOrderByCreatedAtDesc(1L, 12L))
                .thenReturn(List.of());
        when(setRepository.findByUserIdAndConceptNodeIdOrderByCreatedAtDesc(1L, 12L))
                .thenReturn(List.of(set(7L, 5)));
        when(attemptRepository.conceptSubPointStats(eq(1L), eq(Question.DOMAIN_CONCEPT), any()))
                .thenReturn(List.<Object[]>of(
                        new Object[]{"虚拟语气", 4L, 3L},
                        new Object[]{"条件句", 4L, 0L}));
        when(aiGateway.status()).thenReturn(new AiDtos.AiStatusResponse("deepseek", true, "deepseek-flash"));
        when(aiGateway.generateConceptExercises(eq(1L), any())).thenAnswer(invocation -> {
            Map<String, String> vars = invocation.getArgument(1);
            return switch (vars.get("section")) {
                case "OBJECTIVE" -> response(objectiveItems());
                case "CLOZE" -> response(List.of(clozeItem("CLOZE", 6)));
                case "READING" -> response(List.of(readingItem("READING", 5)));
                default -> response(List.of());
            };
        });

        service.generate(1L, 12L, "BEGINNER");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> vars = ArgumentCaptor.forClass(Map.class);
        verify(aiGateway, org.mockito.Mockito.times(3))
                .generateConceptExercises(eq(1L), vars.capture());
        Map<String, String> objective = vars.getAllValues().stream()
                .filter(value -> "OBJECTIVE".equals(value.get("section")))
                .findFirst()
                .orElseThrow();
        assertThat(objective.get("subPoints"))
                .contains("虚拟语气")
                .contains("条件句")
                .contains("薄弱项")
                .contains("本节目标");
    }

    @Test
    void historyListsAttemptsNewestFirstAndChecksOwnership() {
        ConceptExerciseSet set = set(7L, 5);
        when(setRepository.findByIdAndUserId(7L, 1L)).thenReturn(Optional.of(set));
        when(nodeRepository.findById(12L)).thenReturn(Optional.of(node(12L, ConceptNodeType.KNOWLEDGE)));
        ConceptExerciseAttempt older = attempt(11L, 3, 5, 60, 2, 4);
        ConceptExerciseAttempt newer = attempt(12L, 4, 5, 80, 3, 4);
        when(attemptRecordRepository.findByUserIdAndSetIdOrderBySubmittedAtDescIdDesc(1L, 7L))
                .thenReturn(List.of(newer, older));

        ConceptExerciseDtos.AttemptHistory history = service.history(1L, 7L);

        assertThat(history.conceptName()).isEqualTo("虚拟语气全解");
        assertThat(history.attempts()).extracting(ConceptExerciseDtos.AttemptSummary::id)
                .containsExactly(12L, 11L);
        assertThat(history.attempts().get(0).percent()).isEqualTo(80);
    }

    @Test
    void attemptDetailRestoresTheStoredReviewSnapshot() throws Exception {
        ConceptExerciseSet set = set(7L, 5);
        when(setRepository.findByIdAndUserId(7L, 1L)).thenReturn(Optional.of(set));
        when(nodeRepository.findById(12L)).thenReturn(Optional.of(node(12L, ConceptNodeType.KNOWLEDGE)));
        ConceptExerciseDtos.ResultItem item = new ConceptExerciseDtos.ResultItem(
                0, "MCQ", "Which is correct?", List.of("a", "b", "c", "d"),
                "a", "a", true, 1, 1, "回答正确。", "解析", "RULE",
                null, List.of(), "虚拟语气");
        ConceptExerciseAttempt record = attempt(21L, 1, 1, 100, 1, 1);
        record.setResultsJson(objectMapper.writeValueAsString(List.of(item)));
        when(attemptRecordRepository.findByIdAndUserIdAndSetId(21L, 1L, 7L))
                .thenReturn(Optional.of(record));

        ConceptExerciseDtos.AttemptDetail detail = service.attemptDetail(1L, 7L, 21L);

        assertThat(detail.attemptId()).isEqualTo(21L);
        assertThat(detail.result().results()).hasSize(1);
        assertThat(detail.result().results().get(0).subPoint()).isEqualTo("虚拟语气");
        assertThat(detail.result().percent()).isEqualTo(100);
    }

    @Test
    void attemptDetailIsScopedToTheOwner() {
        ConceptExerciseSet set = set(7L, 5);
        when(setRepository.findByIdAndUserId(7L, 1L)).thenReturn(Optional.of(set));
        when(attemptRecordRepository.findByIdAndUserIdAndSetId(21L, 1L, 7L))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.attemptDetail(1L, 7L, 21L))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("CONCEPT_ATTEMPT_NOT_FOUND"));
    }

    // ---- Fixtures ---------------------------------------------------------

    private ConceptGenDtos.Response response(List<ConceptGenDtos.GenItem> items) {
        return new ConceptGenDtos.Response("deepseek", "deepseek-flash",
                "concept-exercise-gen-v3", items);
    }

    private List<ConceptGenDtos.GenItem> objectiveItems() {
        List<ConceptGenDtos.GenItem> items = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            items.add(mcq("Question " + i, i % 2 == 0 ? "option a" : "option c"));
        }
        items.add(new ConceptGenDtos.GenItem("TRUE_FALSE", "Statement 1", List.of("TRUE", "FALSE"),
                "TRUE", "解析", "", List.of(), "虚拟语气"));
        items.add(new ConceptGenDtos.GenItem("TRUE_FALSE", "Statement 2", List.of("TRUE", "FALSE"),
                "FALSE", "解析", "", List.of(), "虚拟语气"));
        items.add(new ConceptGenDtos.GenItem("PRODUCE", "Make a sentence.", List.of(),
                "If I were you, I would retry.", "解析", "", List.of(), "虚拟语气"));
        return items;
    }

    private ConceptGenDtos.GenItem mcq(String prompt, String answer) {
        return new ConceptGenDtos.GenItem("MCQ", prompt,
                List.of("option a", "option b", "option c", "option d"),
                answer, "解析", "", List.of(), "虚拟语气");
    }

    private ConceptGenDtos.GenItem clozeItem(String type, int subCount) {
        List<ConceptGenDtos.GenSubQuestion> subs = new ArrayList<>();
        for (int i = 0; i < subCount; i++) {
            subs.add(new ConceptGenDtos.GenSubQuestion((i + 1) + ".",
                    List.of("option a", "option b", "option c", "option d"),
                    i % 2 == 0 ? "option a" : "option b", "解析"));
        }
        String material = "Passage " + type + " ___1___ ... " + "___" + subCount + "___";
        return new ConceptGenDtos.GenItem(type, "阅读下面短文，从每题所给的四个选项中选出最佳选项。",
                List.of(), "", "", material, subs, "虚拟语气");
    }

    private ConceptGenDtos.GenItem readingItem(String type, int subCount) {
        return readingItem(type, subCount, true);
    }

    /** {@code withStems=false} mimics the v1 output bug: sub-questions only numbered. */
    private ConceptGenDtos.GenItem readingItem(String type, int subCount, boolean withStems) {
        List<ConceptGenDtos.GenSubQuestion> subs = new ArrayList<>();
        for (int i = 0; i < subCount; i++) {
            String stem = withStems
                    ? "What does the passage say about point " + (i + 1) + "?"
                    : String.valueOf(i + 1);
            subs.add(new ConceptGenDtos.GenSubQuestion(stem,
                    List.of("option a", "option b", "option c", "option d"),
                    i % 2 == 0 ? "option a" : "option b", "解析"));
        }
        return new ConceptGenDtos.GenItem(type, "阅读下面短文，根据短文内容选择最佳答案。",
                List.of(), "", "", "An original " + type + " passage about the concept.", subs, "虚拟语气");
    }

    private ConceptNode node(Long id, ConceptNodeType type) {
        ConceptNode node = new ConceptNode();
        node.setId(id);
        node.setName("虚拟语气全解");
        node.setSummary("与事实相反的假设");
        node.setNodeType(type);
        node.setContentMd("# 虚拟语气\n\n## 一、虚拟语气\n\nIf I were you, I would ...");
        return node;
    }

    private LearnerProfile profile(String cefr) {
        LearnerProfile profile = new LearnerProfile();
        profile.setCefrLevel(cefr);
        profile.setTechStack("Java");
        return profile;
    }

    private ConceptExerciseSet set(Long id, int maxScore) {
        ConceptExerciseSet set = new ConceptExerciseSet();
        set.setId(id);
        set.setUserId(1L);
        set.setConceptNodeId(12L);
        set.setDifficulty(ConceptExerciseDifficulty.BEGINNER);
        set.setTotalQuestions(4);
        set.setMaxScore(maxScore);
        set.setAttemptCount(0);
        set.setLearnerLevel("B1");
        return set;
    }

    private Question mcqQuestion(int sort, String answer) {
        Question question = baseQuestion(sort, "MCQ");
        question.setPrompt("Which is correct?");
        question.setOptionsJson("[\"option a\",\"option b\",\"option c\",\"option d\"]");
        question.setAnswer(answer);
        question.setExplanation("解析");
        return question;
    }

    private Question trueFalseQuestion(int sort, String answer) {
        Question question = baseQuestion(sort, "TRUE_FALSE");
        question.setPrompt("Statement");
        question.setOptionsJson("[\"TRUE\",\"FALSE\"]");
        question.setAnswer(answer);
        question.setExplanation("解析");
        return question;
    }

    private Question clozeQuestion(int sort) {
        Question question = baseQuestion(sort, "CLOZE");
        question.setPrompt("阅读下面短文，从每题所给的四个选项中选出最佳选项。");
        question.setOptionsJson("[]");
        question.setMaterial("Passage ___1___ ... ___2___");
        question.setSubQuestionsJson("""
                [
                  {"stem":"1","options":["option a","option b","option c","option d"],
                   "answer":"option a","explanation":"解析1"},
                  {"stem":"2","options":["option a","option b","option c","option d"],
                   "answer":"option b","explanation":"解析2"}
                ]
                """);
        question.setAnswer("[\"option a\",\"option b\"]");
        return question;
    }

    private Question openQuestion(int sort) {
        Question question = baseQuestion(sort, "PRODUCE");
        question.setPrompt("Make a sentence with the subjunctive.");
        question.setOptionsJson("[]");
        question.setAnswer("If I were you, I would retry.");
        question.setExplanation("虚拟语气解析");
        return question;
    }

    private ConceptExerciseAttempt attempt(Long id, int score, int maxScore, int percent,
                                           int correct, int total) {
        ConceptExerciseAttempt attempt = new ConceptExerciseAttempt();
        attempt.setId(id);
        attempt.setUserId(1L);
        attempt.setSetId(7L);
        attempt.setScore(score);
        attempt.setMaxScore(maxScore);
        attempt.setPercent(percent);
        attempt.setCorrectQuestions(correct);
        attempt.setTotalQuestions(total);
        attempt.setSubmittedAt(Instant.parse("2026-12-08T08:00:00Z"));
        return attempt;
    }

    private Question baseQuestion(int sort, String type) {
        Question question = new Question();
        question.setQuestionKey("cp-" + sort);
        question.setDomain(Question.DOMAIN_CONCEPT);
        question.setConceptSetId(7L);
        question.setSubPoint("虚拟语气");
        question.setType(type);
        question.setSource("AI");
        question.setSortOrder(sort);
        return question;
    }

    private static TransactionTemplate passThroughTransactions() {
        TransactionTemplate template = mock(TransactionTemplate.class);
        when(template.execute(any())).thenAnswer(invocation ->
                ((TransactionCallback<Object>) invocation.getArgument(0)).doInTransaction(null));
        return template;
    }
}
