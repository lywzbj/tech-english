package com.techenglish.concept.exercise;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.ai.AiDtos;
import com.techenglish.ai.AiGateway;
import com.techenglish.ai.AiProperties;
import com.techenglish.ai.ConceptGenDtos;
import com.techenglish.ai.GrammarGenDtos;
import com.techenglish.ai.PromptRegistry;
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
import com.techenglish.question.QuestionType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Concept-practice generation, reading and grading.
 *
 * <p>Papers are private to one learner even though the concept tree is shared:
 * every set is looked up by {@code id + userId}, and generated questions carry
 * {@code concept_set_id}. Model calls deliberately run outside database
 * transactions; only the final save / attempt update is transactional.
 *
 * <p>Scoring follows the product rule: single items are worth 1 point, a cloze
 * or reading passage is worth its sub-question count, and a composite item is
 * marked correct only when every sub-question is correct (partial credit still
 * scores).
 */
@Service
@RequiredArgsConstructor
public class ConceptExerciseService {

    private static final int GENERATION_ATTEMPTS = 2;
    private static final int MAX_LECTURE_CHARS = 6000;
    private static final int MAX_PROMPT_CHARS = 2000;
    private static final int MAX_EXPLANATION_CHARS = 600;
    private static final int MAX_MATERIAL_CHARS = 8000;
    private static final int MAX_ANSWER_CHARS = 2000;
    /** Cloze stems are the bare blank number; reading stems are full questions. */
    private static final int MAX_SUB_STEM_CHARS = 300;
    private static final int MIN_READING_STEM_CHARS = 8;
    private static final Pattern BARE_QUESTION_NUMBER =
            Pattern.compile("(?i)^(?:question\\s*)?\\d+\\s*[.、:：)\\-]?$");
    private static final int MAX_RECENT_PROMPTS = 30;
    private static final int MAX_EXISTING_CHARS = 3000;
    private static final String JUDGE_DEGRADED_FEEDBACK =
            "AI 判分暂不可用，已按 0 分计，请参考参考答案自评。";
    private static final String QUICK_PROMPT_PURPOSE = "concept-quick-practice-gen";
    private static final int QUICK_MIN_QUESTIONS = 5;
    private static final int QUICK_MAX_QUESTIONS = 20;
    private static final int QUICK_OUTPUT_PER_QUESTION = 260;
    private static final int QUICK_OUTPUT_FLOOR = 500;
    private static final int QUICK_OUTPUT_CAP = 12_000;
    private static final String MEMORY_PROMPT_PURPOSE = "concept-memory-gen";
    private static final Pattern BLANK_MARKER = Pattern.compile("_{3,}");
    private static final String FILL_ANSWER_SEPARATOR = "~";
    private static final int MAX_FILL_VARIANTS = 6;
    private static final int MAX_FILL_VARIANT_CHARS = 200;

    private final ConceptNodeRepository nodeRepository;
    private final ConceptExerciseSetRepository setRepository;
    private final ConceptExerciseAttemptRepository attemptRecordRepository;
    private final QuestionRepository questionRepository;
    private final QuestionAttemptRepository attemptRepository;
    private final LearnerProfileRepository profileRepository;
    private final AiGateway aiGateway;
    private final AiProperties aiProperties;
    private final PromptRegistry promptRegistry;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    // ---- Read -------------------------------------------------------------

    public ConceptExerciseDtos.SetupResponse setup(Long userId, Long nodeId) {
        ConceptNode node = requireKnowledgeNode(nodeId);
        String cefr = cefrOf(userId);
        AiDtos.AiStatusResponse status = aiGateway.status();
        boolean aiConfigured = status.configured()
                && !"mock".equalsIgnoreCase(status.provider());
        List<ConceptSubPointStats> subPointStats = subPointStats(userId, node);
        List<ConceptExerciseSet> setEntities =
                setRepository.findByUserIdAndConceptNodeIdOrderByCreatedAtDesc(userId, nodeId);
        Map<Long, Integer> historyCounts = historyCounts(userId, setEntities);
        List<ConceptExerciseDtos.SetSummary> sets = setEntities.stream()
                .map(set -> toSummary(set, historyCounts.getOrDefault(set.getId(), 0)))
                .toList();
        return new ConceptExerciseDtos.SetupResponse(
                node.getId(),
                node.getName(),
                node.getSummary(),
                cefr,
                ConceptExerciseDifficulty.recommendedFor(cefr).name(),
                aiConfigured,
                levelDtos(),
                memoryPracticeConfig(),
                subPointStats.stream()
                        .map(stat -> new ConceptExerciseDtos.SubPointStatDto(
                                stat.label(), stat.attempts(), stat.correct(),
                                stat.accuracy(), stat.weak()))
                        .toList(),
                sets);
    }

    public ConceptExerciseDtos.SetDetail detail(Long userId, Long setId) {
        ConceptExerciseSet set = requireOwnedSet(userId, setId);
        List<Question> questions =
                questionRepository.findByConceptSetIdAndDeletedOrderBySortOrderAsc(setId, 0);
        return toDetail(set, questions);
    }

    /** Every submitted sitting of one set, newest first. */
    public ConceptExerciseDtos.AttemptHistory history(Long userId, Long setId) {
        ConceptExerciseSet set = requireOwnedSet(userId, setId);
        List<ConceptExerciseDtos.AttemptSummary> attempts = attemptRecordRepository
                .findByUserIdAndSetIdOrderBySubmittedAtDescIdDesc(userId, setId).stream()
                .map(record -> new ConceptExerciseDtos.AttemptSummary(
                        record.getId(), record.getScore(), record.getMaxScore(), record.getPercent(),
                        record.getCorrectQuestions(), record.getTotalQuestions(),
                        record.getSubmittedAt()))
                .toList();
        return new ConceptExerciseDtos.AttemptHistory(
                set.getId(), set.getConceptNodeId(), conceptName(set.getConceptNodeId()),
                set.getDifficulty().name(), set.getDifficulty().getLabel(),
                set.getTotalQuestions(), set.getMaxScore(), attempts, draftOf(set));
    }

    /** One stored sitting with the full per-question review snapshot. */
    public ConceptExerciseDtos.AttemptDetail attemptDetail(Long userId, Long setId, Long attemptId) {
        ConceptExerciseSet set = requireOwnedSet(userId, setId);
        ConceptExerciseAttempt record = attemptRecordRepository
                .findByIdAndUserIdAndSetId(attemptId, userId, setId)
                .orElseThrow(() -> ApiException.notFound("CONCEPT_ATTEMPT_NOT_FOUND", "做题记录不存在"));
        List<ConceptExerciseDtos.ResultItem> results = readResultItems(record.getResultsJson());
        ConceptExerciseDtos.SubmitResponse result = new ConceptExerciseDtos.SubmitResponse(
                record.getScore(), record.getMaxScore(), record.getPercent(),
                record.getCorrectQuestions(), record.getTotalQuestions(), record.getWarning(),
                record.getSubmittedAt(), results);
        return new ConceptExerciseDtos.AttemptDetail(
                record.getId(), set.getId(), set.getConceptNodeId(),
                conceptName(set.getConceptNodeId()), set.getDifficulty().name(),
                set.getDifficulty().getLabel(), set.getTotalQuestions(), set.getMaxScore(),
                record.getSubmittedAt(), result);
    }

    // ---- Generate ---------------------------------------------------------

    public ConceptExerciseDtos.SetDetail generate(Long userId, Long nodeId, String difficultyCode) {
        ConceptNode node = requireKnowledgeNode(nodeId);
        ConceptExerciseDifficulty difficulty = parseDifficulty(difficultyCode);
        requireAiConfigured();

        String cefr = cefrOf(userId);
        String techStack = profileRepository.findByUserId(userId)
                .map(LearnerProfile::getTechStack)
                .orElse("");
        List<String> recent = recentPrompts(userId, nodeId);
        List<ConceptSubPointStats> subPointStats = subPointStats(userId, node);

        SectionResult objective = generateObjective(userId, node, difficulty, cefr, techStack,
                recent, subPointStats);
        SectionResult cloze = generateComposite(userId, node, difficulty, cefr, techStack,
                "CLOZE", difficulty.getClozeCount(), subPointStats);
        SectionResult reading = generateComposite(userId, node, difficulty, cefr, techStack,
                "READING", difficulty.getReadingCount(), subPointStats);

        List<ConceptGenDtos.GenItem> items = new ArrayList<>();
        items.addAll(objective.items());
        items.addAll(cloze.items());
        items.addAll(reading.items());

        String provider = firstNonBlank(objective.provider(), cloze.provider(), reading.provider());
        String model = firstNonBlank(objective.model(), cloze.model(), reading.model());
        String promptVersion = firstNonBlank(objective.promptVersion(), cloze.promptVersion(),
                reading.promptVersion());

        Long setId = transactionTemplate.execute(status ->
                saveSet(userId, nodeId, difficulty, cefr, items, provider, model, promptVersion,
                        ConceptExerciseMode.FULL));
        if (setId == null) {
            throw new IllegalStateException("Concept exercise set was not saved");
        }
        return detail(userId, setId);
    }

    // ---- Web recall practice (memory mode) --------------------------------

    /**
     * Generates a "要点记忆练习" set: MCQ, fill-in-blank and sentence-making
     * items focused on memorizing the lecture's key points. The question count
     * (10..30) and its exact type split come from {@link ConceptMemoryMix}.
     */
    public ConceptExerciseDtos.SetDetail generateMemory(Long userId, Long nodeId,
                                                        Integer requestedCount) {
        ConceptNode node = requireKnowledgeNode(nodeId);
        if (!ConceptMemoryMix.inRange(requestedCount)) {
            throw ApiException.badRequest("CONCEPT_MEMORY_COUNT_INVALID",
                    "出题数量需在 " + ConceptMemoryMix.MIN_QUESTIONS + "–"
                            + ConceptMemoryMix.MAX_QUESTIONS + " 之间");
        }
        int count = requestedCount;
        ConceptMemoryMix.Mix mix = ConceptMemoryMix.of(count);
        requireAiConfigured();

        String cefr = cefrOf(userId);
        ConceptExerciseDifficulty difficulty = ConceptExerciseDifficulty.recommendedFor(cefr);
        String techStack = profileRepository.findByUserId(userId)
                .map(LearnerProfile::getTechStack)
                .orElse("");
        List<String> recent = recentPrompts(userId, nodeId);
        List<ConceptSubPointStats> subPointStats = subPointStats(userId, node);

        SectionResult section = generateMemorySection(userId, node, difficulty, cefr, techStack,
                mix, recent, subPointStats);

        Long setId = transactionTemplate.execute(status ->
                saveSet(userId, nodeId, difficulty, cefr, section.items(), section.provider(),
                        section.model(), section.promptVersion(), ConceptExerciseMode.MEMORY));
        if (setId == null) {
            throw new IllegalStateException("Concept memory practice set was not saved");
        }
        return detail(userId, setId);
    }

    private SectionResult generateMemorySection(Long userId, ConceptNode node,
                                                ConceptExerciseDifficulty difficulty,
                                                String cefr, String techStack,
                                                ConceptMemoryMix.Mix mix, List<String> recent,
                                                List<ConceptSubPointStats> subPointStats) {
        List<String> subPoints = subPointStats.stream().map(ConceptSubPointStats::label).toList();
        List<ConceptGenDtos.GenItem> accepted = new ArrayList<>();
        Set<String> seen = recent.stream()
                .map(this::promptKey)
                .collect(Collectors.toCollection(HashSet::new));
        String existing = joinPrompts(recent);
        String provider = "";
        String model = "";
        String promptVersion = "";

        for (int attempt = 0; attempt < GENERATION_ATTEMPTS; attempt++) {
            ConceptGenDtos.Response response = callMemoryGeneration(userId, node, difficulty, cefr,
                    techStack, mix, existing, subPointStats);
            provider = response.provider();
            model = response.model();
            promptVersion = response.promptVersion();
            for (ConceptGenDtos.GenItem raw : response.items()) {
                ConceptGenDtos.GenItem valid = validateMemoryItem(raw, subPoints);
                if (valid != null && seen.add(promptKey(valid.prompt()))) {
                    accepted.add(valid);
                }
            }
            if (memoryComplete(accepted, mix)) {
                break;
            }
            existing = appendPrompts(existing, accepted.stream()
                    .map(ConceptGenDtos.GenItem::prompt)
                    .toList());
        }

        if (!memoryComplete(accepted, mix)) {
            throw ApiException.unavailable("AI 出题数量或质量不达标，请重试");
        }
        List<ConceptGenDtos.GenItem> trimmed = new ArrayList<>();
        addUpTo(trimmed, accepted, "MCQ", mix.mcqCount());
        addUpTo(trimmed, accepted, "FILL_BLANK", mix.fillBlankCount());
        addUpTo(trimmed, accepted, "PRODUCE", mix.produceCount());
        return new SectionResult(trimmed, provider, model, promptVersion);
    }

    private ConceptGenDtos.Response callMemoryGeneration(Long userId, ConceptNode node,
                                                          ConceptExerciseDifficulty difficulty,
                                                          String cefr, String techStack,
                                                          ConceptMemoryMix.Mix mix, String existing,
                                                          List<ConceptSubPointStats> subPointStats) {
        Map<String, String> vars = new HashMap<>();
        vars.put("concept", node.getName());
        vars.put("summary", nullToEmpty(node.getSummary()));
        vars.put("difficultyLabel", difficulty.getLabel());
        vars.put("difficultyTarget", difficulty.getTarget());
        vars.put("difficultyCefr", difficulty.getCefrHint());
        vars.put("learnerLevel", cefr);
        vars.put("questionCount", String.valueOf(mix.questionCount()));
        vars.put("requirements", memoryRequirements(mix));
        vars.put("techStack", nullToEmpty(techStack));
        vars.put("subPoints", ConceptSubPointPlanner.promptBlock(subPointStats, mix.questionCount()));
        vars.put("existing", existing);
        vars.put("lecture", lectureExcerpt(node.getContentMd()));
        return aiGateway.generateConceptMemoryExercises(userId, vars);
    }

    private String memoryRequirements(ConceptMemoryMix.Mix mix) {
        return "MCQ: " + mix.mcqCount()
                + "; FILL_BLANK: " + mix.fillBlankCount()
                + "; PRODUCE: " + mix.produceCount();
    }

    private boolean memoryComplete(List<ConceptGenDtos.GenItem> accepted, ConceptMemoryMix.Mix mix) {
        return countType(accepted, "MCQ") >= mix.mcqCount()
                && countType(accepted, "FILL_BLANK") >= mix.fillBlankCount()
                && countType(accepted, "PRODUCE") >= mix.produceCount();
    }

    // ---- App direct quick practice ----------------------------------------

    /**
     * Builds the prompt and generation limits for the Android app to call the
     * OpenAI-compatible provider configured inside the app bundle. Model
     * connection settings (base URL, model, API key) are never returned by the
     * server, and this method never calls the model itself.
     */
    public ConceptExerciseDtos.QuickPrepareResponse prepareQuickPractice(
            Long userId, Long nodeId, Integer requestedCount) {
        int count = requireQuickCount(requestedCount);
        ConceptNode node = requireKnowledgeNode(nodeId);

        String cefr = cefrOf(userId);
        ConceptExerciseDifficulty difficulty = ConceptExerciseDifficulty.recommendedFor(cefr);
        String techStack = profileRepository.findByUserId(userId)
                .map(LearnerProfile::getTechStack)
                .orElse("");
        List<ConceptSubPointStats> stats = subPointStats(userId, node);
        int mcqCount = quickMcqCount(count);
        int trueFalseCount = count - mcqCount;

        Map<String, String> vars = new HashMap<>();
        vars.put("concept", node.getName());
        vars.put("summary", nullToEmpty(node.getSummary()));
        vars.put("difficultyLabel", difficulty.getLabel());
        vars.put("difficultyTarget", difficulty.getTarget());
        vars.put("difficultyCefr", difficulty.getCefrHint());
        vars.put("learnerLevel", cefr);
        vars.put("questionCount", String.valueOf(count));
        vars.put("requirements", "MCQ: " + mcqCount + "; TRUE_FALSE: " + trueFalseCount);
        vars.put("techStack", nullToEmpty(techStack));
        vars.put("subPoints", ConceptSubPointPlanner.promptBlock(stats, count));
        vars.put("existing", joinPrompts(recentPrompts(userId, nodeId)));
        vars.put("lecture", lectureExcerpt(nullToEmpty(node.getContentMd())));

        return new ConceptExerciseDtos.QuickPrepareResponse(
                node.getId(),
                node.getName(),
                count,
                difficulty.name(),
                difficulty.getLabel(),
                promptRegistry.versionLabel(QUICK_PROMPT_PURPOSE),
                quickOutputBudget(count),
                Math.max(30, aiProperties.getHeavyTimeoutSeconds()),
                mcqCount,
                trueFalseCount,
                promptRegistry.systemPrompt(QUICK_PROMPT_PURPOSE),
                promptRegistry.render(QUICK_PROMPT_PURPOSE, vars));
    }

    /**
     * Persists questions generated by the app directly. Every item is revalidated
     * here with the same objective-question rules used by server-side generation;
     * the set then uses the normal detail/submit/history endpoints.
     */
    public ConceptExerciseDtos.SetDetail saveQuickPractice(
            Long userId, Long nodeId, ConceptExerciseDtos.QuickSaveRequest request) {
        if (request == null) {
            throw quickInvalid("缺少练习内容");
        }
        int count = requireQuickCount(request.questionCount());
        if (request.questions() == null || request.questions().size() != count) {
            throw quickInvalid("题目数量与请求不一致");
        }
        String promptVersion = clean(request.promptVersion(), 40);
        if (promptVersion == null) {
            throw quickInvalid("缺少提示词版本");
        }
        ConceptNode node = requireKnowledgeNode(nodeId);
        List<String> subPoints = ConceptSubPointExtractor.fromLecture(
                node.getContentMd(), node.getName());
        int expectedMcq = quickMcqCount(count);
        int expectedTrueFalse = count - expectedMcq;
        int actualMcq = 0;
        int actualTrueFalse = 0;
        List<ConceptGenDtos.GenItem> accepted = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (int i = 0; i < request.questions().size(); i++) {
            ConceptExerciseDtos.QuickQuestion raw = request.questions().get(i);
            int number = i + 1;
            if (raw == null) {
                throw quickInvalid("第 " + number + " 题为空");
            }
            String type = normalizeType(raw.type());
            if (!"MCQ".equals(type) && !"TRUE_FALSE".equals(type)) {
                throw quickInvalid("第 " + number + " 题题型不支持，只能生成选择题或判断题");
            }
            ConceptGenDtos.GenItem candidate = new ConceptGenDtos.GenItem(
                    type,
                    raw.prompt(),
                    raw.options(),
                    raw.answer(),
                    raw.explanation(),
                    "",
                    List.of(),
                    raw.subPoint());
            ConceptGenDtos.GenItem valid = validateObjectiveItem(candidate, subPoints);
            if (valid == null) {
                throw quickInvalid("第 " + number + " 题的选项、答案、解析或细分点不合法");
            }
            if (!seen.add(promptKey(valid.prompt()))) {
                throw quickInvalid("第 " + number + " 题与前面的题目重复");
            }
            if ("MCQ".equals(valid.type())) {
                actualMcq++;
            } else {
                actualTrueFalse++;
            }
            accepted.add(valid);
        }
        if (actualMcq != expectedMcq || actualTrueFalse != expectedTrueFalse) {
            throw quickInvalid("选择题和判断题数量需分别为 "
                    + expectedMcq + " 道和 " + expectedTrueFalse + " 道");
        }

        String cefr = cefrOf(userId);
        ConceptExerciseDifficulty difficulty = ConceptExerciseDifficulty.recommendedFor(cefr);
        String provider = aiProperties.getProvider();
        String model = aiProperties.getModel();
        Long setId = transactionTemplate.execute(status ->
                saveSet(userId, nodeId, difficulty, cefr, accepted, provider, model, promptVersion,
                        ConceptExerciseMode.QUICK));
        if (setId == null) {
            throw new IllegalStateException("Concept quick practice set was not saved");
        }
        return detail(userId, setId);
    }

    private int requireQuickCount(Integer requested) {
        if (requested == null || requested < QUICK_MIN_QUESTIONS
                || requested > QUICK_MAX_QUESTIONS) {
            throw quickInvalid("出题数量需在 " + QUICK_MIN_QUESTIONS + "–"
                    + QUICK_MAX_QUESTIONS + " 之间");
        }
        return requested;
    }

    private int quickMcqCount(int total) {
        return (total * 3 + 2) / 5;
    }

    private int quickOutputBudget(int questionCount) {
        int needed = questionCount * QUICK_OUTPUT_PER_QUESTION + QUICK_OUTPUT_FLOOR;
        return Math.min(QUICK_OUTPUT_CAP, Math.max(aiProperties.getMaxOutputTokens(), needed));
    }

    private ApiException quickInvalid(String message) {
        return ApiException.badRequest("CONCEPT_QUICK_PRACTICE_INVALID", message);
    }

    private SectionResult generateObjective(Long userId, ConceptNode node,
                                           ConceptExerciseDifficulty difficulty,
                                           String cefr, String techStack, List<String> recent,
                                           List<ConceptSubPointStats> subPointStats) {
        List<String> subPoints = subPointStats.stream().map(ConceptSubPointStats::label).toList();
        List<ConceptGenDtos.GenItem> accepted = new ArrayList<>();
        Set<String> seen = recent.stream()
                .map(this::promptKey)
                .collect(Collectors.toCollection(HashSet::new));
        String existing = joinPrompts(recent);
        String provider = "";
        String model = "";
        String promptVersion = "";

        for (int attempt = 0; attempt < GENERATION_ATTEMPTS; attempt++) {
            ConceptGenDtos.Response response = callGeneration(userId, node, difficulty, cefr, techStack,
                    "OBJECTIVE", objectiveRequirements(difficulty), existing, subPointStats);
            provider = response.provider();
            model = response.model();
            promptVersion = response.promptVersion();
            for (ConceptGenDtos.GenItem raw : response.items()) {
                ConceptGenDtos.GenItem valid = validateObjectiveItem(raw, subPoints);
                if (valid != null && seen.add(promptKey(valid.prompt()))) {
                    accepted.add(valid);
                }
            }
            if (objectiveComplete(accepted, difficulty)) {
                break;
            }
            existing = appendPrompts(existing, accepted.stream()
                    .map(ConceptGenDtos.GenItem::prompt)
                    .toList());
        }

        if (!objectiveComplete(accepted, difficulty)) {
            throw ApiException.unavailable("AI 出题数量或质量不达标，请重试");
        }
        return new SectionResult(trimObjective(accepted, difficulty), provider, model, promptVersion);
    }

    private SectionResult generateComposite(Long userId, ConceptNode node,
                                            ConceptExerciseDifficulty difficulty,
                                            String cefr, String techStack,
                                            String type, int expectedCount,
                                            List<ConceptSubPointStats> subPointStats) {
        int subCount = "CLOZE".equals(type)
                ? ConceptExerciseDifficulty.CLOZE_BLANKS
                : ConceptExerciseDifficulty.READING_QUESTIONS;
        List<String> subPoints = subPointStats.stream().map(ConceptSubPointStats::label).toList();
        List<ConceptGenDtos.GenItem> accepted = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String existing = "";
        String provider = "";
        String model = "";
        String promptVersion = "";

        for (int attempt = 0; attempt < GENERATION_ATTEMPTS; attempt++) {
            ConceptGenDtos.Response response = callGeneration(userId, node, difficulty, cefr, techStack,
                    type, compositeRequirements(type, expectedCount), existing, subPointStats);
            provider = response.provider();
            model = response.model();
            promptVersion = response.promptVersion();
            for (ConceptGenDtos.GenItem raw : response.items()) {
                ConceptGenDtos.GenItem valid = validateCompositeItem(raw, type, subCount, subPoints);
                if (valid != null && seen.add(compositeKey(valid))) {
                    accepted.add(valid);
                }
            }
            if (accepted.size() >= expectedCount) {
                break;
            }
            existing = appendPrompts(existing, accepted.stream()
                    .map(ConceptGenDtos.GenItem::prompt)
                    .toList());
        }

        if (accepted.size() < expectedCount) {
            throw ApiException.unavailable("AI 出题数量或质量不达标，请重试");
        }
        return new SectionResult(accepted.subList(0, expectedCount), provider, model, promptVersion);
    }

    private ConceptGenDtos.Response callGeneration(Long userId, ConceptNode node,
                                                   ConceptExerciseDifficulty difficulty,
                                                   String cefr, String techStack,
                                                   String section, String requirements,
                                                   String existing,
                                                   List<ConceptSubPointStats> subPointStats) {
        Map<String, String> vars = new HashMap<>();
        vars.put("concept", node.getName());
        vars.put("summary", nullToEmpty(node.getSummary()));
        vars.put("difficultyLabel", difficulty.getLabel());
        vars.put("difficultyTarget", difficulty.getTarget());
        vars.put("difficultyCefr", difficulty.getCefrHint());
        vars.put("learnerLevel", cefr);
        vars.put("section", section);
        vars.put("requirements", requirements);
        vars.put("techStack", nullToEmpty(techStack));
        vars.put("existing", existing);
        vars.put("subPoints", ConceptSubPointPlanner.promptBlock(subPointStats,
                sectionSlots(difficulty, section)));
        vars.put("lecture", lectureExcerpt(node.getContentMd()));
        return aiGateway.generateConceptExercises(userId, vars);
    }

    private int sectionSlots(ConceptExerciseDifficulty difficulty, String section) {
        return switch (section) {
            case "OBJECTIVE" -> difficulty.getObjectiveCount();
            case "CLOZE" -> difficulty.getClozeCount();
            case "READING" -> difficulty.getReadingCount();
            default -> 0;
        };
    }

    // ---- Submit -----------------------------------------------------------

    public ConceptExerciseDtos.SubmitResponse submit(Long userId, Long setId,
                                                     ConceptExerciseDtos.SubmitRequest request) {
        ConceptExerciseSet set = requireOwnedSet(userId, setId);
        List<Question> questions =
                questionRepository.findByConceptSetIdAndDeletedOrderBySortOrderAsc(setId, 0);
        if (questions.isEmpty()) {
            throw ApiException.notFound("CONCEPT_EXERCISE_EMPTY", "这套练习没有题目");
        }

        Map<Integer, String> answers = new HashMap<>();
        for (ConceptExerciseDtos.AnswerItem item : request.answers()) {
            answers.put(item.index(), item.answer() == null ? "" : item.answer().strip());
        }

        List<ConceptExerciseDtos.ResultItem> results = new ArrayList<>();
        List<PendingOpen> pending = new ArrayList<>();
        for (Question question : questions) {
            int index = indexOf(question);
            String answer = answers.getOrDefault(index, "");
            if (QuestionType.isComposite(question.getType())) {
                results.add(gradeComposite(question, index, answer));
            } else if ("MCQ".equals(question.getType()) || "TRUE_FALSE".equals(question.getType())) {
                results.add(gradeChoice(question, index, answer));
            } else if ("FILL_BLANK".equals(question.getType())) {
                results.add(gradeFillBlank(question, index, answer));
            } else if (answer.isBlank()) {
                results.add(openResult(question, index, answer, false, 0,
                        "未作答，本题按 0 分计。"));
            } else {
                results.add(openResult(question, index, answer, false, 0, ""));
                pending.add(new PendingOpen(index, question, answer, results.size() - 1));
            }
        }

        String warning = null;
        if (!pending.isEmpty()) {
            ConceptNode node = nodeRepository.findById(set.getConceptNodeId()).orElse(null);
            JudgeOutcome outcome = judgeOpen(userId, node, pending);
            warning = outcome.warning();
            for (PendingOpen item : pending) {
                ConceptExerciseDtos.ResultItem graded = outcome.results().get(item.index());
                results.set(item.position(), graded != null
                        ? graded
                        : openResult(item.question(), item.index(), item.answer(), false, 0,
                        JUDGE_DEGRADED_FEEDBACK));
            }
        }

        int score = results.stream().mapToInt(ConceptExerciseDtos.ResultItem::score).sum();
        int maxScore = results.stream().mapToInt(ConceptExerciseDtos.ResultItem::maxScore).sum();
        int correctQuestions = (int) results.stream()
                .filter(ConceptExerciseDtos.ResultItem::correct)
                .count();
        int percent = maxScore == 0 ? 0 : (int) Math.round(score * 100.0 / maxScore);
        Instant submittedAt = Instant.now();
        String warningValue = warning;

        transactionTemplate.execute(status -> {
            persistAttempt(userId, set, questions, results, score, maxScore, percent,
                    correctQuestions, warningValue, submittedAt);
            return null;
        });

        return new ConceptExerciseDtos.SubmitResponse(score, maxScore, percent, correctQuestions,
                results.size(), warningValue, submittedAt, results);
    }

    /**
     * Saves the unsubmitted answers as a draft snapshot so leaving the page or
     * closing the app loses nothing; the next open restores answers and position.
     * Sending no non-blank answer clears the draft. Submitting also clears it.
     */
    public ConceptExerciseDtos.SaveDraftResponse saveDraft(
            Long userId, Long setId, ConceptExerciseDtos.SaveDraftRequest request) {
        ConceptExerciseSet set = requireOwnedSet(userId, setId);
        List<Question> questions =
                questionRepository.findByConceptSetIdAndDeletedOrderBySortOrderAsc(setId, 0);
        if (questions.isEmpty()) {
            throw ApiException.notFound("CONCEPT_EXERCISE_EMPTY", "这套练习没有题目");
        }
        Set<Integer> validIndices = new HashSet<>();
        for (Question question : questions) {
            validIndices.add(indexOf(question));
        }
        Map<Integer, String> cleaned = new TreeMap<>();
        if (request.answers() != null) {
            for (ConceptExerciseDtos.AnswerItem item : request.answers()) {
                if (item == null || item.index() == null || !validIndices.contains(item.index())) {
                    continue;
                }
                String answer = item.answer() == null ? "" : item.answer().strip();
                if (answer.isEmpty()) {
                    cleaned.remove(item.index());
                } else {
                    cleaned.put(item.index(), answer);
                }
            }
        }
        if (cleaned.isEmpty()) {
            clearDraft(set);
            setRepository.save(set);
            return new ConceptExerciseDtos.SaveDraftResponse(null, 0);
        }
        int maxIndex = Math.max(0, questions.size() - 1);
        int lastIndex = request.lastQuestionIndex() == null ? 0
                : Math.max(0, Math.min(request.lastQuestionIndex(), maxIndex));
        List<ConceptExerciseDtos.AnswerItem> answers = cleaned.entrySet().stream()
                .map(entry -> new ConceptExerciseDtos.AnswerItem(entry.getKey(), entry.getValue()))
                .toList();
        Instant savedAt = Instant.now();
        set.setDraftAnswersJson(writeJson(answers));
        set.setDraftQuestionIndex(lastIndex);
        set.setDraftUpdatedAt(savedAt);
        setRepository.save(set);
        return new ConceptExerciseDtos.SaveDraftResponse(savedAt, answers.size());
    }

    private ConceptExerciseDtos.ResultItem gradeChoice(Question question, int index, String answer) {
        boolean correct = !answer.isBlank()
                && normalize(answer).equals(normalize(question.getAnswer()));
        String feedback = correct
                ? "回答正确。"
                : answer.isBlank() ? "未作答，见解析。" : "回答错误，见解析。";
        return new ConceptExerciseDtos.ResultItem(
                index,
                question.getType(),
                question.getPrompt(),
                readOptions(question.getOptionsJson()),
                answer,
                question.getAnswer(),
                correct,
                correct ? 1 : 0,
                1,
                feedback,
                nullToEmpty(question.getExplanation()),
                "RULE",
                null,
                List.of(),
                question.getSubPoint());
    }

    private ConceptExerciseDtos.ResultItem gradeFillBlank(Question question, int index, String answer) {
        boolean correct = false;
        if (!answer.isBlank() && question.getAnswer() != null) {
            String given = normalize(answer);
            for (String variant : question.getAnswer().split(FILL_ANSWER_SEPARATOR)) {
                if (!variant.isBlank() && normalize(variant).equals(given)) {
                    correct = true;
                    break;
                }
            }
        }
        String feedback = correct
                ? "回答正确。"
                : answer.isBlank() ? "未作答，见解析。" : "回答错误，见解析。";
        return new ConceptExerciseDtos.ResultItem(
                index,
                question.getType(),
                question.getPrompt(),
                List.of(),
                answer,
                question.getAnswer(),
                correct,
                correct ? 1 : 0,
                1,
                feedback,
                nullToEmpty(question.getExplanation()),
                "RULE",
                null,
                List.of(),
                question.getSubPoint());
    }

    private ConceptExerciseDtos.ResultItem gradeComposite(Question question, int index, String answer) {
        List<SubQuestionData> subs = readSubQuestions(question.getSubQuestionsJson());
        List<String> userAnswers = parseAnswerArray(answer);
        List<ConceptExerciseDtos.SubResult> subResults = new ArrayList<>();
        int score = 0;
        for (int i = 0; i < subs.size(); i++) {
            SubQuestionData sub = subs.get(i);
            String yourAnswer = i < userAnswers.size() ? userAnswers.get(i) : "";
            boolean correct = !yourAnswer.isBlank()
                    && normalize(yourAnswer).equals(normalize(sub.answer()));
            if (correct) {
                score++;
            }
            subResults.add(new ConceptExerciseDtos.SubResult(
                    sub.stem(),
                    sub.options() == null ? List.of() : sub.options(),
                    yourAnswer,
                    sub.answer(),
                    correct,
                    correct ? 1 : 0,
                    1,
                    nullToEmpty(sub.explanation())));
        }
        int maxScore = subs.size();
        boolean allCorrect = maxScore > 0 && score == maxScore;
        return new ConceptExerciseDtos.ResultItem(
                index,
                question.getType(),
                question.getPrompt(),
                List.of(),
                answer,
                question.getAnswer(),
                allCorrect,
                score,
                maxScore,
                "答对 " + score + "/" + maxScore + " 个小题。",
                nullToEmpty(question.getExplanation()),
                "RULE",
                question.getMaterial(),
                subResults,
                question.getSubPoint());
    }

    private ConceptExerciseDtos.ResultItem openResult(Question question, int index, String answer,
                                                      boolean correct, int score, String feedback) {
        return new ConceptExerciseDtos.ResultItem(
                index,
                question.getType(),
                question.getPrompt(),
                List.of(),
                answer,
                question.getAnswer(),
                correct,
                score,
                1,
                feedback,
                nullToEmpty(question.getExplanation()),
                "AI",
                null,
                List.of(),
                question.getSubPoint());
    }

    private JudgeOutcome judgeOpen(Long userId, ConceptNode node, List<PendingOpen> pending) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (PendingOpen item : pending) {
            Map<String, Object> payload = new HashMap<>();
            payload.put("index", item.index());
            payload.put("type", item.question().getType());
            payload.put("prompt", item.question().getPrompt());
            payload.put("reference", item.question().getAnswer());
            payload.put("answer", item.answer());
            items.add(payload);
        }

        String point = node == null
                ? "英语知识点"
                : node.getName() + (node.getSummary() == null ? "" : " — " + node.getSummary());
        try {
            GrammarGenDtos.JudgePayload payload = aiGateway.judgeGrammarAnswers(userId, Map.of(
                    "point", point,
                    "items", writeJson(items)));
            Map<Integer, GrammarGenDtos.JudgeVerdict> verdicts = new HashMap<>();
            if (payload.verdicts() != null) {
                for (GrammarGenDtos.JudgeVerdict verdict : payload.verdicts()) {
                    if (verdict != null && verdict.index() != null) {
                        verdicts.put(verdict.index(), verdict);
                    }
                }
            }
            Map<Integer, ConceptExerciseDtos.ResultItem> graded = new HashMap<>();
            boolean missing = false;
            for (PendingOpen item : pending) {
                GrammarGenDtos.JudgeVerdict verdict = verdicts.get(item.index());
                if (verdict == null) {
                    missing = true;
                    continue;
                }
                boolean correct = Boolean.TRUE.equals(verdict.correct());
                String feedback = clean(verdict.feedback(), 300);
                graded.put(item.index(), openResult(item.question(), item.index(), item.answer(),
                        correct, correct ? 1 : 0,
                        feedback == null ? (correct ? "回答正确。" : "回答错误，请参考参考答案。") : feedback));
            }
            String warning = missing ? "部分造句/改写题未返回 AI 判分，已按 0 分计，请参考参考答案。" : null;
            return new JudgeOutcome(graded, warning);
        } catch (RuntimeException ex) {
            Map<Integer, ConceptExerciseDtos.ResultItem> graded = new HashMap<>();
            for (PendingOpen item : pending) {
                graded.put(item.index(), openResult(item.question(), item.index(), item.answer(),
                        false, 0, JUDGE_DEGRADED_FEEDBACK));
            }
            return new JudgeOutcome(graded, JUDGE_DEGRADED_FEEDBACK);
        }
    }

    // ---- Validation -------------------------------------------------------

    private ConceptGenDtos.GenItem validateMemoryItem(ConceptGenDtos.GenItem raw,
                                                      List<String> subPoints) {
        if (raw == null) {
            return null;
        }
        String type = normalizeType(raw.type());
        if (!Set.of("MCQ", "FILL_BLANK", "PRODUCE").contains(type)) {
            return null;
        }
        if ("MCQ".equals(type) || "PRODUCE".equals(type)) {
            return validateObjectiveItem(raw, subPoints);
        }
        String subPoint = ConceptSubPointExtractor.match(raw.subPoint(), subPoints);
        if (subPoint == null) {
            return null;
        }
        String prompt = clean(raw.prompt(), MAX_PROMPT_CHARS);
        String explanation = clean(raw.explanation(), MAX_EXPLANATION_CHARS);
        if (prompt == null || explanation == null || !singleBlank(prompt)) {
            return null;
        }
        if (!cleanOptions(raw.options()).isEmpty()) {
            return null;
        }
        if (raw.material() != null && !raw.material().isBlank()) {
            return null;
        }
        if (raw.subQuestions() != null && !raw.subQuestions().isEmpty()) {
            return null;
        }
        String answer = canonicalFillAnswer(raw.answer());
        if (answer == null) {
            return null;
        }
        return new ConceptGenDtos.GenItem("FILL_BLANK", prompt, List.of(), answer, explanation,
                "", List.of(), subPoint);
    }

    /** Exactly one blank marker `___`; multiple blanks make rule grading ambiguous. */
    private boolean singleBlank(String prompt) {
        Matcher matcher = BLANK_MARKER.matcher(prompt);
        return matcher.find() && !matcher.find();
    }

    /**
     * Canonicalizes `~`-separated accepted answers: trims, drops empty parts,
     * dedupes case/whitespace-insensitively and returns null when nothing valid
     * remains or more than {@value #MAX_FILL_VARIANTS} variants are supplied.
     */
    private String canonicalFillAnswer(String raw) {
        if (raw == null) {
            return null;
        }
        String[] parts = raw.split(FILL_ANSWER_SEPARATOR, -1);
        if (parts.length > MAX_FILL_VARIANTS) {
            return null;
        }
        List<String> variants = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String part : parts) {
            String value = part == null ? "" : part.strip();
            if (value.isEmpty()) {
                continue;
            }
            if (value.length() > MAX_FILL_VARIANT_CHARS) {
                return null;
            }
            if (seen.add(normalize(value))) {
                variants.add(value);
            }
        }
        if (variants.isEmpty() || variants.size() > MAX_FILL_VARIANTS) {
            return null;
        }
        return String.join(FILL_ANSWER_SEPARATOR, variants);
    }

    private ConceptGenDtos.GenItem validateObjectiveItem(ConceptGenDtos.GenItem raw,
                                                          List<String> subPoints) {
        if (raw == null) {
            return null;
        }
        String type = normalizeType(raw.type());
        if (!Set.of("MCQ", "TRUE_FALSE", "PRODUCE", "TRANSFORM").contains(type)) {
            return null;
        }
        String subPoint = ConceptSubPointExtractor.match(raw.subPoint(), subPoints);
        if (subPoint == null) {
            return null;
        }
        String prompt = clean(raw.prompt(), MAX_PROMPT_CHARS);
        String explanation = clean(raw.explanation(), MAX_EXPLANATION_CHARS);
        if (prompt == null || explanation == null) {
            return null;
        }
        List<String> options = cleanOptions(raw.options());

        if ("MCQ".equals(type)) {
            if (!validOptions(options)) {
                return null;
            }
            String answer = canonicalOption(raw.answer(), options);
            if (answer == null) {
                return null;
            }
            return new ConceptGenDtos.GenItem(type, prompt, options, answer, explanation, "",
                    List.of(), subPoint);
        }
        if ("TRUE_FALSE".equals(type)) {
            String answer = normalizeTrueFalse(raw.answer());
            if (answer == null) {
                return null;
            }
            return new ConceptGenDtos.GenItem(type, prompt, List.of("TRUE", "FALSE"), answer,
                    explanation, "", List.of(), subPoint);
        }
        String answer = clean(raw.answer(), MAX_ANSWER_CHARS);
        if (answer == null || !options.isEmpty()) {
            return null;
        }
        return new ConceptGenDtos.GenItem(type, prompt, List.of(), answer, explanation, "",
                List.of(), subPoint);
    }

    private ConceptGenDtos.GenItem validateCompositeItem(ConceptGenDtos.GenItem raw,
                                                          String expectedType, int subCount,
                                                          List<String> subPoints) {
        if (raw == null || !expectedType.equals(normalizeType(raw.type()))) {
            return null;
        }
        String subPoint = ConceptSubPointExtractor.match(raw.subPoint(), subPoints);
        if (subPoint == null) {
            return null;
        }
        String prompt = clean(raw.prompt(), MAX_PROMPT_CHARS);
        String material = clean(raw.material(), MAX_MATERIAL_CHARS);
        if (prompt == null || material == null
                || raw.subQuestions() == null || raw.subQuestions().size() != subCount) {
            return null;
        }
        List<ConceptGenDtos.GenSubQuestion> subs = new ArrayList<>();
        for (int i = 0; i < raw.subQuestions().size(); i++) {
            ConceptGenDtos.GenSubQuestion sub = raw.subQuestions().get(i);
            if (sub == null) {
                return null;
            }
            String stem;
            if ("CLOZE".equals(expectedType)) {
                // Blanks are numbered in the passage (___1___), so the label is
                // always the blank number regardless of what the model returned.
                stem = String.valueOf(i + 1);
            } else {
                stem = clean(sub.stem(), MAX_SUB_STEM_CHARS);
                if (!validReadingStem(stem)) {
                    return null;
                }
            }
            String explanation = clean(sub.explanation(), MAX_EXPLANATION_CHARS);
            List<String> options = cleanOptions(sub.options());
            if (explanation == null || !validOptions(options)) {
                return null;
            }
            String answer = canonicalOption(sub.answer(), options);
            if (answer == null) {
                return null;
            }
            subs.add(new ConceptGenDtos.GenSubQuestion(stem, options, answer, explanation));
        }
        // The top-level answer/explanation are generated as empty for composites;
        // grading recomputes them from the sub-questions.
        return new ConceptGenDtos.GenItem(expectedType, prompt, List.of(), "", "", material, subs,
                subPoint);
    }

    private boolean objectiveComplete(List<ConceptGenDtos.GenItem> accepted,
                                      ConceptExerciseDifficulty difficulty) {
        return countType(accepted, "MCQ") >= difficulty.getMcqCount()
                && countType(accepted, "TRUE_FALSE") >= difficulty.getTrueFalseCount()
                && countType(accepted, "PRODUCE") >= difficulty.getProduceCount()
                && countType(accepted, "TRANSFORM") >= difficulty.getTransformCount();
    }

    private List<ConceptGenDtos.GenItem> trimObjective(List<ConceptGenDtos.GenItem> accepted,
                                                       ConceptExerciseDifficulty difficulty) {
        List<ConceptGenDtos.GenItem> trimmed = new ArrayList<>();
        addUpTo(trimmed, accepted, "MCQ", difficulty.getMcqCount());
        addUpTo(trimmed, accepted, "TRUE_FALSE", difficulty.getTrueFalseCount());
        addUpTo(trimmed, accepted, "PRODUCE", difficulty.getProduceCount());
        addUpTo(trimmed, accepted, "TRANSFORM", difficulty.getTransformCount());
        return trimmed;
    }

    private void addUpTo(List<ConceptGenDtos.GenItem> target, List<ConceptGenDtos.GenItem> source,
                         String type, int limit) {
        int added = 0;
        for (ConceptGenDtos.GenItem item : source) {
            if (added >= limit) {
                return;
            }
            if (type.equals(item.type())) {
                target.add(item);
                added++;
            }
        }
    }

    private int countType(List<ConceptGenDtos.GenItem> items, String type) {
        return (int) items.stream().filter(item -> type.equals(item.type())).count();
    }

    // ---- Persistence ------------------------------------------------------

    private Long saveSet(Long userId, Long nodeId, ConceptExerciseDifficulty difficulty, String cefr,
                         List<ConceptGenDtos.GenItem> items, String provider, String model,
                         String promptVersion, ConceptExerciseMode mode) {
        ConceptExerciseSet set = new ConceptExerciseSet();
        set.setUserId(userId);
        set.setConceptNodeId(nodeId);
        set.setDifficulty(difficulty);
        set.setMode(mode == null ? ConceptExerciseMode.FULL : mode);
        set.setTotalQuestions(items.size());
        set.setMaxScore(items.stream().mapToInt(this::maxScore).sum());
        set.setLearnerLevel(cefr);
        set.setAttemptCount(0);
        set.setProvider(provider);
        set.setModel(model);
        set.setPromptVersion(promptVersion);
        setRepository.save(set);

        List<Question> rows = new ArrayList<>();
        int sort = 1;
        for (ConceptGenDtos.GenItem item : items) {
            Question question = new Question();
            question.setQuestionKey("cp-" + UUID.randomUUID());
            question.setDomain(Question.DOMAIN_CONCEPT);
            question.setConceptSetId(set.getId());
            question.setSubPoint(item.subPoint());
            question.setType(item.type());
            question.setLevel(difficulty.ordinal() + 1);
            question.setPrompt(item.prompt());
            question.setOptionsJson(writeJson(item.options()));
            question.setAnswer(composite(item)
                    ? writeJson(item.subQuestions().stream()
                    .map(ConceptGenDtos.GenSubQuestion::answer)
                    .toList())
                    : item.answer());
            question.setExplanation(item.explanation());
            question.setMaterial(composite(item) ? item.material() : null);
            question.setSubQuestionsJson(composite(item)
                    ? writeJson(item.subQuestions())
                    : null);
            question.setSource("AI");
            question.setSortOrder(sort++);
            question.setPromptVersion(promptVersion);
            question.setProvider(provider);
            question.setModel(model);
            rows.add(question);
        }
        questionRepository.saveAll(rows);
        return set.getId();
    }

    private void persistAttempt(Long userId, ConceptExerciseSet set, List<Question> questions,
                                List<ConceptExerciseDtos.ResultItem> results,
                                int score, int maxScore, int percent, int correctQuestions,
                                String warning, Instant submittedAt) {
        set.setAttemptCount(set.getAttemptCount() + 1);
        if (set.getBestScore() == null || score > set.getBestScore()) {
            set.setBestScore(score);
        }
        set.setLastAttemptAt(submittedAt);
        // 交卷成功后清空未交卷草稿，下次打开从空白开始。
        clearDraft(set);
        setRepository.save(set);

        Map<Integer, Question> byIndex = new HashMap<>();
        for (Question question : questions) {
            byIndex.put(indexOf(question), question);
        }
        List<QuestionAttempt> rows = new ArrayList<>();
        for (ConceptExerciseDtos.ResultItem result : results) {
            Question question = byIndex.get(result.index());
            if (question == null) {
                continue;
            }
            QuestionAttempt attempt = new QuestionAttempt();
            attempt.setUserId(userId);
            attempt.setDomain(Question.DOMAIN_CONCEPT);
            attempt.setQuestionKey(question.getQuestionKey());
            attempt.setAnswer(result.yourAnswer() == null ? "" : result.yourAnswer());
            attempt.setCorrect(result.correct());
            rows.add(attempt);
        }
        attemptRepository.saveAll(rows);

        ConceptExerciseAttempt record = new ConceptExerciseAttempt();
        record.setUserId(userId);
        record.setSetId(set.getId());
        record.setScore(score);
        record.setMaxScore(maxScore);
        record.setPercent(percent);
        record.setCorrectQuestions(correctQuestions);
        record.setTotalQuestions(results.size());
        record.setSubmittedAt(submittedAt);
        record.setWarning(warning);
        record.setResultsJson(writeJson(results));
        attemptRecordRepository.save(record);
    }

    // ---- Mapping / helpers ------------------------------------------------

    private Map<Long, Integer> historyCounts(Long userId, List<ConceptExerciseSet> sets) {
        if (sets.isEmpty()) {
            return Map.of();
        }
        List<Long> setIds = sets.stream().map(ConceptExerciseSet::getId).toList();
        Map<Long, Integer> counts = new HashMap<>();
        for (Object[] row : attemptRecordRepository.countBySetIds(userId, setIds)) {
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).intValue());
        }
        return counts;
    }

    private ConceptExerciseDtos.SetSummary toSummary(ConceptExerciseSet set, int historyCount) {
        ConceptExerciseDtos.DraftSnapshot draft = draftOf(set);
        return new ConceptExerciseDtos.SetSummary(
                set.getId(),
                set.getMode().name(),
                set.getDifficulty().name(),
                set.getDifficulty().getLabel(),
                set.getTotalQuestions(),
                set.getMaxScore(),
                set.getAttemptCount(),
                historyCount,
                set.getBestScore(),
                set.getCreatedAt(),
                set.getLastAttemptAt(),
                draft == null ? 0 : draft.answers().size(),
                draft == null ? null : draft.updatedAt());
    }

    private String conceptName(Long nodeId) {
        return nodeRepository.findById(nodeId)
                .map(ConceptNode::getName)
                .orElse("已删除的知识点");
    }

    /**
     * Joins the current lecture's section labels with this learner's all-time
     * per-question attempts. Old labels that disappeared from the lecture are
     * ignored, so renaming a heading starts a fresh (empty) bucket instead of
     * mixing two different sections.
     */
    private List<ConceptSubPointStats> subPointStats(Long userId, ConceptNode node) {
        List<String> labels = ConceptSubPointExtractor.fromLecture(node.getContentMd(), node.getName());
        List<ConceptExerciseSet> sets =
                setRepository.findByUserIdAndConceptNodeIdOrderByCreatedAtDesc(userId, node.getId());
        Map<String, int[]> counts = new HashMap<>();
        if (!sets.isEmpty()) {
            List<Long> setIds = sets.stream().map(ConceptExerciseSet::getId).toList();
            for (Object[] row : attemptRepository.conceptSubPointStats(
                    userId, Question.DOMAIN_CONCEPT, setIds)) {
                String label = (String) row[0];
                if (label == null || label.isBlank()) {
                    continue;
                }
                int attempts = ((Number) row[1]).intValue();
                int wrong = row[2] == null ? 0 : ((Number) row[2]).intValue();
                counts.put(label, new int[]{attempts, Math.max(0, attempts - wrong)});
            }
        }
        return labels.stream()
                .map(label -> {
                    int[] count = counts.getOrDefault(label, new int[]{0, 0});
                    return new ConceptSubPointStats(label, count[0], count[1]);
                })
                .toList();
    }

    private List<ConceptExerciseDtos.ResultItem> readResultItems(String json) {
        try {
            return objectMapper.readValue(json,
                    new TypeReference<List<ConceptExerciseDtos.ResultItem>>() {
                    });
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not read concept exercise attempt snapshot", ex);
        }
    }

    private ConceptExerciseDtos.DraftSnapshot draftOf(ConceptExerciseSet set) {
        if (set.getDraftAnswersJson() == null || set.getDraftAnswersJson().isBlank()) {
            return null;
        }
        List<ConceptExerciseDtos.AnswerItem> answers;
        try {
            answers = objectMapper.readValue(set.getDraftAnswersJson(),
                    new TypeReference<List<ConceptExerciseDtos.AnswerItem>>() {
                    });
        } catch (JsonProcessingException ex) {
            // A corrupt draft should never break opening the practice page.
            return null;
        }
        if (answers == null || answers.isEmpty()) {
            return null;
        }
        int lastIndex = set.getDraftQuestionIndex() == null
                ? 0 : Math.max(0, set.getDraftQuestionIndex());
        Instant updatedAt = set.getDraftUpdatedAt() == null
                ? set.getUpdatedAt() : set.getDraftUpdatedAt();
        return new ConceptExerciseDtos.DraftSnapshot(answers, lastIndex, updatedAt);
    }

    private void clearDraft(ConceptExerciseSet set) {
        set.setDraftAnswersJson(null);
        set.setDraftQuestionIndex(null);
        set.setDraftUpdatedAt(null);
    }

    private ConceptExerciseDtos.SetDetail toDetail(ConceptExerciseSet set, List<Question> questions) {
        String conceptName = nodeRepository.findById(set.getConceptNodeId())
                .map(ConceptNode::getName)
                .orElse("已删除的知识点");
        return new ConceptExerciseDtos.SetDetail(
                set.getId(),
                set.getMode().name(),
                set.getConceptNodeId(),
                conceptName,
                set.getDifficulty().name(),
                set.getDifficulty().getLabel(),
                set.getTotalQuestions(),
                set.getMaxScore(),
                set.getCreatedAt(),
                questions.stream().map(this::toView).toList(),
                draftOf(set));
    }

    private ConceptExerciseDtos.QuestionView toView(Question question) {
        return new ConceptExerciseDtos.QuestionView(
                indexOf(question),
                question.getType(),
                question.getPrompt(),
                readOptions(question.getOptionsJson()),
                question.getMaterial(),
                readSubQuestions(question.getSubQuestionsJson()).stream()
                        .map(sub -> new ConceptExerciseDtos.SubQuestionView(
                                sub.stem(),
                                sub.options() == null ? List.of() : sub.options()))
                        .toList());
    }

    private ConceptExerciseDtos.MemoryPracticeConfig memoryPracticeConfig() {
        List<ConceptExerciseDtos.MemoryMixDto> mixes = ConceptMemoryMix.all().stream()
                .map(mix -> new ConceptExerciseDtos.MemoryMixDto(
                        mix.questionCount(), mix.mcqCount(),
                        mix.fillBlankCount(), mix.produceCount()))
                .toList();
        return new ConceptExerciseDtos.MemoryPracticeConfig(
                ConceptMemoryMix.MIN_QUESTIONS,
                ConceptMemoryMix.MAX_QUESTIONS,
                ConceptMemoryMix.DEFAULT_QUESTIONS,
                mixes);
    }

    private List<ConceptExerciseDtos.LevelDto> levelDtos() {
        return ConceptExerciseDifficulty.levels().stream()
                .map(level -> new ConceptExerciseDtos.LevelDto(
                        level.name(),
                        level.getLabel(),
                        level.getTarget(),
                        level.getCefrHint(),
                        level.getTotalQuestions(),
                        level.getMcqCount(),
                        level.getTrueFalseCount(),
                        level.getProduceCount(),
                        level.getTransformCount(),
                        level.getClozeCount(),
                        level.getReadingCount(),
                        ConceptExerciseDifficulty.CLOZE_BLANKS,
                        ConceptExerciseDifficulty.READING_QUESTIONS,
                        level.getMaxScore(),
                        level.getEstimatedMinutes()))
                .toList();
    }

    private ConceptNode requireKnowledgeNode(Long nodeId) {
        ConceptNode node = nodeRepository.findById(nodeId)
                .orElseThrow(() -> ApiException.notFound("CONCEPT_NODE_NOT_FOUND", "概念节点不存在"));
        if (node.getNodeType() != ConceptNodeType.KNOWLEDGE) {
            throw ApiException.badRequest("CONCEPT_NOT_KNOWLEDGE", "只有知识节点可以生成练习");
        }
        if (node.getContentMd() == null || node.getContentMd().isBlank()) {
            throw ApiException.badRequest("CONCEPT_CONTENT_REQUIRED", "该知识节点还没有讲义");
        }
        return node;
    }

    private ConceptExerciseSet requireOwnedSet(Long userId, Long setId) {
        return setRepository.findByIdAndUserId(setId, userId)
                .orElseThrow(() -> ApiException.notFound("CONCEPT_EXERCISE_NOT_FOUND", "练习不存在"));
    }

    private String cefrOf(Long userId) {
        return profileRepository.findByUserId(userId)
                .map(LearnerProfile::getCefrLevel)
                .filter(value -> value != null && !value.isBlank())
                .map(value -> value.trim().toUpperCase(Locale.ROOT))
                .orElse("A2");
    }

    private void requireAiConfigured() {
        AiDtos.AiStatusResponse status = aiGateway.status();
        if (!status.configured()) {
            throw ApiException.badRequest("AI_NOT_CONFIGURED",
                    "未配置 AI_API_KEY / AI_BASE_URL，无法生成练习");
        }
        if ("mock".equalsIgnoreCase(status.provider())) {
            throw ApiException.badRequest("AI_NOT_CONFIGURED",
                    "当前为演示模式，配置 AI 后才能生成练习");
        }
    }

    private ConceptExerciseDifficulty parseDifficulty(String code) {
        if (code == null) {
            throw ApiException.badRequest("CONCEPT_EXERCISE_DIFFICULTY_INVALID", "请选择练习难度");
        }
        try {
            return ConceptExerciseDifficulty.fromCode(code);
        } catch (IllegalArgumentException ex) {
            throw ApiException.badRequest("CONCEPT_EXERCISE_DIFFICULTY_INVALID", "不支持的练习难度");
        }
    }

    private String objectiveRequirements(ConceptExerciseDifficulty difficulty) {
        return "MCQ: " + difficulty.getMcqCount()
                + "; TRUE_FALSE: " + difficulty.getTrueFalseCount()
                + "; PRODUCE: " + difficulty.getProduceCount()
                + "; TRANSFORM: " + difficulty.getTransformCount();
    }

    private String compositeRequirements(String type, int count) {
        if ("CLOZE".equals(type)) {
            return "CLOZE: " + count + " passage(s); each passage has exactly "
                    + ConceptExerciseDifficulty.CLOZE_BLANKS + " blanks, each with 4 options";
        }
        return "READING: " + count + " passage(s); each passage has exactly "
                + ConceptExerciseDifficulty.READING_QUESTIONS + " sub-questions; every sub-question"
                + " has a full English question stem (never a bare number) and 4 options";
    }

    private List<String> recentPrompts(Long userId, Long nodeId) {
        List<ConceptExerciseSet> recent =
                setRepository.findTop2ByUserIdAndConceptNodeIdOrderByCreatedAtDesc(userId, nodeId);
        if (recent.isEmpty()) {
            return List.of();
        }
        List<Long> ids = recent.stream().map(ConceptExerciseSet::getId).toList();
        return questionRepository.findByConceptSetIdInAndDeletedOrderBySortOrderAsc(ids, 0).stream()
                .map(Question::getPrompt)
                .filter(prompt -> prompt != null && !prompt.isBlank())
                .limit(MAX_RECENT_PROMPTS)
                .toList();
    }

    private String joinPrompts(List<String> prompts) {
        String joined = prompts.stream()
                .map(prompt -> "- " + prompt)
                .collect(Collectors.joining("\n"));
        return joined.length() <= MAX_EXISTING_CHARS
                ? joined
                : joined.substring(0, MAX_EXISTING_CHARS) + "\n…";
    }

    private String appendPrompts(String existing, List<String> prompts) {
        if (prompts.isEmpty()) {
            return existing;
        }
        String extra = joinPrompts(prompts);
        String combined = existing.isBlank() ? extra : existing + "\n" + extra;
        return combined.length() <= MAX_EXISTING_CHARS
                ? combined
                : combined.substring(0, MAX_EXISTING_CHARS) + "\n…";
    }

    private String lectureExcerpt(String contentMd) {
        return contentMd.length() <= MAX_LECTURE_CHARS
                ? contentMd
                : contentMd.substring(0, MAX_LECTURE_CHARS) + "\n…";
    }

    private String promptKey(String prompt) {
        return normalize(prompt);
    }

    private String compositeKey(ConceptGenDtos.GenItem item) {
        String material = item.material() == null ? "" : item.material();
        return promptKey(item.prompt()) + "|" + normalize(material.length() <= 160
                ? material
                : material.substring(0, 160));
    }

    private String normalizeType(String type) {
        String value = type == null ? "" : type.trim().toUpperCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');
        return switch (value) {
            case "MCQ", "MULTIPLE_CHOICE", "SINGLE_CHOICE" -> "MCQ";
            case "TRUE_FALSE", "TRUEFALSE", "TF", "JUDGEMENT", "JUDGMENT" -> "TRUE_FALSE";
            case "PRODUCE", "MAKE_SENTENCE", "SENTENCE_MAKING" -> "PRODUCE";
            case "FILL_BLANK", "FILL", "BLANK", "FILL_BLANKS",
                 "FILL_IN_BLANK", "FILL_IN_THE_BLANK" -> "FILL_BLANK";
            case "TRANSFORM", "REWRITE" -> "TRANSFORM";
            case "CLOZE", "CLOSE" -> "CLOZE";
            case "READING", "READING_COMPREHENSION" -> "READING";
            default -> value;
        };
    }

    private String normalizeTrueFalse(String answer) {
        if (answer == null) {
            return null;
        }
        return switch (answer.trim().toUpperCase(Locale.ROOT)) {
            case "TRUE", "T", "YES", "正确", "对" -> "TRUE";
            case "FALSE", "F", "NO", "错误", "错" -> "FALSE";
            default -> null;
        };
    }

    private List<String> cleanOptions(List<String> options) {
        if (options == null) {
            return List.of();
        }
        return options.stream()
                .filter(Objects::nonNull)
                .map(String::strip)
                .filter(option -> !option.isEmpty())
                .toList();
    }

    private boolean validOptions(List<String> options) {
        return options.size() == 4
                && options.stream().map(this::normalize).distinct().count() == 4;
    }

    /**
     * A reading sub-question must carry the actual question text; a bare number
     * (e.g. {@code "3"}) or {@code "Question 3"} leaves the learner with options
     * but nothing to answer, so the item is rejected and the section retried.
     */
    private boolean validReadingStem(String stem) {
        return stem != null
                && stem.length() >= MIN_READING_STEM_CHARS
                && stem.chars().anyMatch(Character::isLetter)
                && !BARE_QUESTION_NUMBER.matcher(stem).matches();
    }

    private String canonicalOption(String answer, List<String> options) {
        if (answer == null) {
            return null;
        }
        String trimmed = answer.strip();
        if (trimmed.length() == 1) {
            int position = "ABCD".indexOf(trimmed.toUpperCase(Locale.ROOT));
            if (position >= 0) {
                return options.get(position);
            }
        }
        for (String option : options) {
            if (normalize(option).equals(normalize(trimmed))) {
                return option;
            }
        }
        return null;
    }

    private String clean(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        if (trimmed.isEmpty() || trimmed.length() > maxLength) {
            return null;
        }
        return trimmed;
    }

    private String normalize(String value) {
        return value == null ? "" : value.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private boolean composite(ConceptGenDtos.GenItem item) {
        return QuestionType.isComposite(item.type());
    }

    private int maxScore(ConceptGenDtos.GenItem item) {
        return composite(item) ? item.subQuestions().size() : 1;
    }

    private int indexOf(Question question) {
        return question.getSortOrder() == null ? 0 : Math.max(0, question.getSortOrder() - 1);
    }

    private List<String> readOptions(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }

    private List<SubQuestionData> readSubQuestions(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<SubQuestionData>>() {
            });
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }

    private List<String> parseAnswerArray(String answer) {
        if (answer == null || answer.isBlank()) {
            return List.of();
        }
        try {
            List<String> values = objectMapper.readValue(answer, new TypeReference<List<String>>() {
            });
            return values.stream().map(value -> value == null ? "" : value.strip()).toList();
        } catch (JsonProcessingException ex) {
            return List.of(answer.strip());
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize concept exercise payload", ex);
        }
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    // ---- Internal records -------------------------------------------------

    private record SectionResult(List<ConceptGenDtos.GenItem> items,
                                 String provider, String model, String promptVersion) {
    }

    private record SubQuestionData(String stem, List<String> options,
                                   String answer, String explanation) {
    }

    private record PendingOpen(int index, Question question, String answer, int position) {
    }

    private record JudgeOutcome(Map<Integer, ConceptExerciseDtos.ResultItem> results, String warning) {
    }
}
