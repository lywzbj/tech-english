package com.techenglish.grammar;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.ai.AiGateway;
import com.techenglish.ai.GrammarGenDtos;
import com.techenglish.common.ApiException;
import com.techenglish.identity.LearnerProfile;
import com.techenglish.identity.LearnerProfileRepository;
import com.techenglish.paper.Paper;
import com.techenglish.paper.PaperItem;
import com.techenglish.paper.PaperItemRepository;
import com.techenglish.paper.PaperProfiles;
import com.techenglish.paper.PaperRepository;
import com.techenglish.paper.PaperStatus;
import com.techenglish.paper.PaperTier;
import com.techenglish.paper.QuestionDifficulty;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionAttempt;
import com.techenglish.question.QuestionAttemptRepository;
import com.techenglish.question.QuestionRepository;
import com.techenglish.question.QuestionType;
import com.techenglish.reading.ReadingTag;
import com.techenglish.reading.ReadingTagRepository;
import com.techenglish.reading.TagGroup;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GrammarService {

    private static final int PASS_SCORE = 80;
    private static final int RECENT_WRONG_LIMIT = 5;
    private static final Set<String> CEFR_LEVELS = Set.of("A1", "A2", "B1", "B2", "C1", "C2");
    private static final String DEFAULT_WORLD = "自定义知识点";
    /** Package-private so tests can assert the "write the lecture first" gate. */
    static final String PLACEHOLDER_CONTENT_MD = """
            ## 核心规则

            （讲义待补充：写下这个知识点的规则要点。）

            ## 怎么用

            （讲义待补充：给出 2-3 个例句，说明使用场景。）

            ## 中国学习者常见错误

            （讲义待补充：记录你踩过的坑。）

            > 学习建议：先补全讲义，再做闯关。题目会由 AI 按讲义内容自动生成。
            """;

    /** Question bank pool marker for questions baked into a persisted paper. */
    private static final String POOL_PAPER = "PAPER";
    /** attempt.mode value for paper submissions. */
    private static final String MODE_PAPER = "PAPER";
    private static final String SOURCE_SEED = "SEED";
    private static final String SOURCE_AI = "AI";
    /** Objective items: answer is matched against an option string. */
    private static final String TYPE_MCQ = "MCQ";

    private final GrammarTopicRepository topicRepository;
    private final GrammarTopicEdgeRepository edgeRepository;
    private final GrammarLessonRepository lessonRepository;
    private final GrammarProgressRepository progressRepository;
    private final QuestionAttemptRepository attemptRepository;
    private final QuestionRepository questionRepository;
    private final PaperRepository paperRepository;
    private final PaperItemRepository paperItemRepository;
    private final ReadingTagRepository tagRepository;
    private final LearnerProfileRepository profileRepository;
    private final AiGateway aiGateway;
    private final ObjectMapper objectMapper;
    /** submit() grades open answers through a slow AI call: the reads and the
     *  grading run outside any transaction and only the persisted results get a
     *  short programmatic one, so a slow model never holds the SQLite write lock. */
    private final org.springframework.transaction.support.TransactionTemplate transactionTemplate;
    /** One generation at a time per paper: a READY paper is immutable, and two tabs
     *  must not both fill the remaining slots with near-duplicate questions. */
    private final ConcurrentMap<Long, Object> paperLocks = new ConcurrentHashMap<>();

    /** Non-final and defaulted so unit tests can run without a Spring context.
     *  When false, prerequisite edges shape only the recommended route and the
     *  knowledge tree; every published topic is enterable. Paper tiers still
     *  unlock one by one. Set GRAMMAR_ENFORCE_PREREQUISITES=true for strict gating. */
    @Value("${app.grammar.enforce-prerequisites:false}")
    private boolean enforcePrerequisites;

    @Transactional(readOnly = true)
    public GrammarDtos.GrammarPathResponse path(Long userId) {
        List<GrammarTopic> topics = topicRepository.findByPublishedTrueOrderByWorldOrderAscSortOrderAsc();
        Map<Long, GrammarProgress> progress = progressRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(GrammarProgress::getTopicId, Function.identity()));
        PrereqGraph graph = loadPrereqGraph(topics);
        List<GrammarDtos.TopicDto> topicDtos = topics.stream()
                .map(topic -> toTopicDto(topic, progress.get(topic.getId()), graph, progress))
                .toList();

        Map<String, List<GrammarDtos.TopicDto>> grouped = new LinkedHashMap<>();
        for (GrammarDtos.TopicDto topic : topicDtos) {
            GrammarTopic entity = topics.stream().filter(t -> t.getId().equals(topic.id())).findFirst().orElseThrow();
            grouped.computeIfAbsent(entity.getWorld(), key -> new ArrayList<>()).add(topic);
        }
        List<GrammarDtos.WorldDto> worlds = new ArrayList<>();
        int worldOrder = 1;
        for (Map.Entry<String, List<GrammarDtos.TopicDto>> entry : grouped.entrySet()) {
            worlds.add(new GrammarDtos.WorldDto(entry.getKey(), worldOrder++, entry.getValue()));
        }
        return new GrammarDtos.GrammarPathResponse(worlds, overallMastery(topics, progress));
    }

    /** Grammar mastery across every published topic, not just the ones already practised. */
    @Transactional(readOnly = true)
    public double overallMastery(Long userId) {
        List<GrammarTopic> topics = topicRepository.findByPublishedTrueOrderByWorldOrderAscSortOrderAsc();
        Map<Long, GrammarProgress> progress = progressRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(GrammarProgress::getTopicId, Function.identity()));
        return overallMastery(topics, progress);
    }

    private double overallMastery(List<GrammarTopic> topics, Map<Long, GrammarProgress> progress) {
        if (topics.isEmpty()) {
            return 0;
        }
        double sum = 0;
        for (GrammarTopic topic : topics) {
            GrammarProgress topicProgress = progress.get(topic.getId());
            sum += topicProgress == null || topicProgress.getMasteryScore() == null
                    ? 0 : topicProgress.getMasteryScore().doubleValue();
        }
        return round(sum / topics.size());
    }

    @Transactional(readOnly = true)
    public GrammarDtos.LessonResponse lesson(Long userId, String slug) {
        GrammarTopic topic = topicRepository.findBySlugAndPublishedTrue(slug)
                .orElseThrow(() -> ApiException.notFound("TOPIC_NOT_FOUND", "语法节点不存在"));
        Map<Long, GrammarProgress> progress = progressRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(GrammarProgress::getTopicId, Function.identity()));
        PrereqGraph graph = loadPrereqGraph(topicRepository.findByPublishedTrueOrderByWorldOrderAscSortOrderAsc());
        GrammarProgress topicProgress = progress.get(topic.getId());
        GrammarDtos.TopicDto topicDto = toTopicDto(topic, topicProgress, graph, progress);
        if (topicDto.locked()) {
            throw ApiException.forbidden("TOPIC_LOCKED", "请先完成前置语法节点");
        }
        GrammarLesson lesson = lessonRepository.findByTopicId(topic.getId())
                .orElseThrow(() -> ApiException.notFound("LESSON_NOT_READY", "这节课还在准备中"));

        return new GrammarDtos.LessonResponse(
                topicDto,
                lesson.getContentMd(),
                readJson(lesson.getExamplesJson(), new TypeReference<List<GrammarDtos.ExampleDto>>() {
                }, List.of()),
                buildHistory(userId, topic.getId(), topicProgress)
        );
    }

    /** Whole knowledge tree (nodes with mastery + dependency edges) for the visualisation view. */
    @Transactional(readOnly = true)
    public GrammarDtos.TreeResponse tree(Long userId) {
        List<GrammarTopic> topics = topicRepository.findByPublishedTrueOrderByWorldOrderAscSortOrderAsc();
        Map<Long, GrammarProgress> progress = progressRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(GrammarProgress::getTopicId, Function.identity()));
        PrereqGraph graph = loadPrereqGraph(topics);
        List<GrammarDtos.TreeNodeDto> nodes = topics.stream().map(topic -> {
            GrammarProgress topicProgress = progress.get(topic.getId());
            return toTreeNodeDto(topic, toTopicDto(topic, topicProgress, graph, progress), topicProgress);
        }).toList();
        List<GrammarDtos.TreeEdgeDto> edges = edgeRepository.findByDeleted(0).stream()
                .filter(edge -> graph.slugById().containsKey(edge.getUpTopicId())
                        && graph.slugById().containsKey(edge.getDownTopicId()))
                .map(edge -> new GrammarDtos.TreeEdgeDto(
                        graph.slugById().get(edge.getUpTopicId()),
                        graph.slugById().get(edge.getDownTopicId()),
                        edge.getEdgeType()))
                .toList();
        return new GrammarDtos.TreeResponse(nodes, edges, overallMastery(topics, progress));
    }

    private GrammarDtos.TreeNodeDto toTreeNodeDto(GrammarTopic topic, GrammarDtos.TopicDto dto,
                                                  GrammarProgress progress) {
        return new GrammarDtos.TreeNodeDto(
                dto.id(),
                dto.slug(),
                dto.title(),
                topic.getWorld(),
                topic.getWorldOrder(),
                dto.sortOrder(),
                dto.cefrLevel(),
                dto.summary(),
                topic.getSource(),
                dto.status(),
                dto.mastery(),
                dto.locked(),
                dto.completed(),
                dto.nextReviewAt(),
                progress == null ? null : progress.getLastPracticedAt(),
                topic.getOriginArticleId(),
                topic.getOriginSentence());
    }

    /** Adds a user-defined knowledge point: topic + lesson (placeholder讲义 when omitted) + prerequisite edges. */
    @Transactional
    public GrammarDtos.TreeNodeDto createTopic(Long userId, GrammarDtos.TopicCreateRequest request) {
        String slug = request.slug().trim().toLowerCase(Locale.ROOT);
        if (topicRepository.existsBySlugAndDeleted(slug, 0)) {
            throw ApiException.badRequest("SLUG_EXISTS", "标识符 " + slug + " 已存在");
        }
        String cefrLevel = request.cefrLevel() == null || request.cefrLevel().isBlank()
                ? "A2" : request.cefrLevel().trim().toUpperCase(Locale.ROOT);
        if (!CEFR_LEVELS.contains(cefrLevel)) {
            throw ApiException.badRequest("INVALID_CEFR", "CEFR 等级只能是 A1/A2/B1/B2/C1/C2");
        }
        List<GrammarTopic> published = topicRepository.findByPublishedTrueOrderByWorldOrderAscSortOrderAsc();
        Map<String, GrammarTopic> bySlug = published.stream()
                .collect(Collectors.toMap(GrammarTopic::getSlug, Function.identity()));
        List<String> prereqSlugs = request.prerequisites() == null ? List.of()
                : request.prerequisites().stream()
                        .filter(Objects::nonNull)
                        .map(value -> value.trim().toLowerCase(Locale.ROOT))
                        .filter(value -> !value.isBlank() && !value.equals(slug))
                        .distinct()
                        .toList();
        List<String> unknown = prereqSlugs.stream().filter(value -> !bySlug.containsKey(value)).toList();
        if (!unknown.isEmpty()) {
            throw ApiException.badRequest("UNKNOWN_PREREQUISITE", "前置知识点不存在: " + String.join(", ", unknown));
        }
        // No cycle check needed: a brand-new node has no incoming edges, so its outgoing
        // edges cannot close a loop. A future "connect two existing nodes" API would need
        // a reachability check over grammar_topic_edge.
        String world = request.world() == null || request.world().isBlank()
                ? DEFAULT_WORLD : request.world().trim();
        int worldOrder = request.worldOrder() != null ? request.worldOrder()
                : published.stream().filter(topic -> topic.getWorld().equals(world))
                        .mapToInt(GrammarTopic::getWorldOrder).max()
                        .orElseGet(() -> published.stream().mapToInt(GrammarTopic::getWorldOrder).max().orElse(0) + 1);
        int sortOrder = published.stream().filter(topic -> topic.getWorld().equals(world))
                .mapToInt(GrammarTopic::getSortOrder).max().orElse(0) + 1;

        GrammarTopic topic = new GrammarTopic();
        topic.setSlug(slug);
        topic.setTitle(request.title().trim());
        topic.setWorld(world);
        topic.setWorldOrder(worldOrder);
        topic.setCefrLevel(cefrLevel);
        topic.setSummary(request.summary().trim());
        topic.setPrerequisites(writeJson(prereqSlugs));
        topic.setSortOrder(sortOrder);
        topic.setPublished(true);
        topic.setSource("USER");
        topic = topicRepository.save(topic);
        for (String prereqSlug : prereqSlugs) {
            edgeRepository.save(GrammarTopicEdge.prerequisite(topic.getId(), bySlug.get(prereqSlug).getId()));
        }

        GrammarLesson lesson = new GrammarLesson();
        lesson.setTopic(topic);
        lesson.setContentMd(request.contentMd() == null || request.contentMd().isBlank()
                ? PLACEHOLDER_CONTENT_MD : request.contentMd());
        lesson.setExamplesJson(writeJson(request.examples() == null ? List.of() : request.examples()));
        lesson.setExercisesJson("[]");
        lesson.setModel("user");
        lesson.setPromptVersion("user-v1");
        lessonRepository.save(lesson);

        Map<Long, GrammarProgress> progress = progressRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(GrammarProgress::getTopicId, Function.identity()));
        PrereqGraph graph = loadPrereqGraph(
                topicRepository.findByPublishedTrueOrderByWorldOrderAscSortOrderAsc());
        return toTreeNodeDto(topic, toTopicDto(topic, null, graph, progress), null);
    }

    /**
     * Replaces the lesson body (+ examples) of a knowledge point. Allowed on seed and
     * custom nodes: ContentSeeder never overwrites an existing lesson, so local edits
     * survive restarts. Editing is independent of the unlock chain (authoring a locked
     * custom node is legitimate), hence no prerequisite check here.
     */
    @Transactional
    public void updateLesson(Long userId, String slug, GrammarDtos.LessonUpdateRequest request) {
        GrammarTopic topic = topicRepository.findBySlugAndPublishedTrue(slug)
                .orElseThrow(() -> ApiException.notFound("TOPIC_NOT_FOUND", "语法节点不存在"));
        GrammarLesson lesson = lessonRepository.findByTopicId(topic.getId())
                .orElseThrow(() -> ApiException.notFound("LESSON_NOT_READY", "这节课还在准备中"));
        lesson.setContentMd(request.contentMd().strip());
        // Examples are optional in the edit request: omitting them must keep the
        // existing seed examples instead of wiping the side panel.
        if (request.examples() != null) {
            lesson.setExamplesJson(writeJson(request.examples()));
        }
        lessonRepository.save(lesson);
    }

    /**
     * Soft-deletes AI questions that are not baked into a persisted paper. Once a
     * paper is READY its items are fixed content, so resetting the bank must never
     * break the paper; only unused leftovers are cleaned up.
     */
    @Transactional
    public GrammarDtos.ResetQuestionsResponse resetAiQuestions(Long userId, String slug) {
        GrammarTopic topic = topicRepository.findBySlugAndPublishedTrue(slug)
                .orElseThrow(() -> ApiException.notFound("TOPIC_NOT_FOUND", "语法节点不存在"));
        List<Question> deletable = topicRows(topic.getId()).stream()
                .filter(row -> !SOURCE_SEED.equals(row.getSource()))
                .filter(row -> !paperItemRepository.existsByQuestionIdAndDeleted(row.getId(), 0))
                .toList();
        deletable.forEach(row -> row.setDeleted(1));
        questionRepository.saveAll(deletable);
        return new GrammarDtos.ResetQuestionsResponse(deletable.size());
    }

    /** Staged paper list for one topic. Missing shells are created lazily, never regenerated. */
    @Transactional
    public GrammarDtos.PaperListResponse papers(Long userId, String slug) {
        GrammarTopic topic = requireTopic(slug);
        Map<Long, GrammarProgress> progress = progressRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(GrammarProgress::getTopicId, Function.identity()));
        PrereqGraph graph = loadPrereqGraph(topicRepository.findByPublishedTrueOrderByWorldOrderAscSortOrderAsc());
        GrammarDtos.TopicDto topicDto = toTopicDto(topic, progress.get(topic.getId()), graph, progress);
        if (topicDto.locked()) {
            throw ApiException.forbidden("TOPIC_LOCKED", "请先完成前置语法节点");
        }

        List<Paper> papers = ensurePapers(topic);
        ensureSeedFallback(topic, papers);
        Map<Long, Double> best = bestScores(userId, topic.getId());
        Map<Integer, Paper> byTier = papers.stream()
                .collect(Collectors.toMap(Paper::getTier, Function.identity(), (a, b) -> a));
        Map<Long, ReadingTag> tags = tagsOf(papers);
        boolean mastered = topicDto.completed();
        List<GrammarDtos.PaperSummaryDto> summaries = papers.stream()
                .map(paper -> toPaperSummary(paper, byTier, best, tags, mastered))
                .toList();
        return new GrammarDtos.PaperListResponse(toPaperTopic(topicDto), summaries, aiConfigured());
    }

    /** One fixed paper with its items. A non-READY paper returns metadata but no exercises. */
    @Transactional
    public GrammarDtos.PaperDetailResponse paper(Long userId, Long paperId) {
        Paper initial = requirePaper(paperId);
        GrammarTopic topic = requireTopic(initial);
        Map<Long, GrammarProgress> progress = progressRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(GrammarProgress::getTopicId, Function.identity()));
        PrereqGraph graph = loadPrereqGraph(topicRepository.findByPublishedTrueOrderByWorldOrderAscSortOrderAsc());
        GrammarDtos.TopicDto topicDto = toTopicDto(topic, progress.get(topic.getId()), graph, progress);
        if (topicDto.locked()) {
            throw ApiException.forbidden("TOPIC_LOCKED", "请先完成前置语法节点");
        }

        PaperContext context = paperContext(userId, topic, topicDto, initial);
        Paper paper = context.target();
        if (!context.summary().unlocked()) {
            throw ApiException.forbidden("PAPER_LOCKED", context.summary().lockedReason());
        }
        List<GrammarDtos.PaperExerciseDto> exercises = PaperStatus.READY.name().equals(paper.getStatus())
                ? toPaperExercises(paper)
                : List.of();
        return new GrammarDtos.PaperDetailResponse(
                context.summary(),
                toPaperTopic(topicDto),
                exercises,
                aiConfigured()
        );
    }

    /**
     * Fills up to one batch of a paper's remaining slots. A READY paper is terminal:
     * the call returns its current state without touching the model or its items.
     */
    public GrammarDtos.PaperGenerateResponse generatePaper(Long userId, Long paperId) {
        Paper paper = requirePaper(paperId);
        Object lock = paperLocks.computeIfAbsent(paperId, key -> new Object());
        synchronized (lock) {
            return generatePaperLocked(userId, paper);
        }
    }

    private GrammarDtos.PaperGenerateResponse generatePaperLocked(Long userId, Paper initial) {
        GrammarTopic topic = requireTopic(initial);
        Map<Long, GrammarProgress> progress = progressRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(GrammarProgress::getTopicId, Function.identity()));
        PrereqGraph graph = loadPrereqGraph(topicRepository.findByPublishedTrueOrderByWorldOrderAscSortOrderAsc());
        GrammarDtos.TopicDto topicDto = toTopicDto(topic, progress.get(topic.getId()), graph, progress);
        if (topicDto.locked()) {
            throw ApiException.forbidden("TOPIC_LOCKED", "请先完成前置语法节点");
        }

        PaperContext context = paperContext(userId, topic, topicDto, initial);
        Paper paper = context.target();
        if (!context.summary().unlocked()) {
            throw ApiException.forbidden("PAPER_LOCKED", context.summary().lockedReason());
        }
        // Fixed content: a READY or seed-fallback paper is never rewritten.
        if (PaperStatus.READY.name().equals(paper.getStatus()) || Paper.SOURCE_SEED.equals(paper.getSource())) {
            return currentPaperState(paper, 0);
        }
        if (!aiConfigured()) {
            throw ApiException.badRequest("AI_NOT_CONFIGURED", "当前 AI 为演示模式或尚未配置，无法生成试卷");
        }
        GrammarLesson lesson = lessonRepository.findByTopicId(topic.getId())
                .orElseThrow(() -> ApiException.notFound("LESSON_NOT_READY", "这节课还在准备中"));
        if (isPlaceholderLesson(lesson)) {
            throw ApiException.badRequest("LESSON_PLACEHOLDER", "请先补全讲义内容，再生成试卷");
        }

        List<PaperItem> items = paperItems(paper.getId());
        List<PaperProfiles.Slot> slots = remainingSlots(paper, items);
        if (slots.isEmpty()) {
            markPaperReady(paper, items, false);
            return currentPaperState(paper, 0);
        }

        int ask = Math.min(PaperProfiles.BATCH_SIZE, slots.size());
        List<PaperProfiles.Slot> batchSlots = new ArrayList<>(slots.subList(0, ask));
        List<Question> rows = topicRows(topic.getId());
        Set<String> seen = rows.stream()
                .map(Question::getPrompt)
                .map(this::normalizePrompt)
                .collect(Collectors.toSet());
        String techStack = profileRepository.findByUserId(userId)
                .map(this::techStackOf)
                .filter(value -> !value.isBlank())
                .orElse("Java, backend APIs, code review");
        GenerationResult result = generateBatch(userId, topic, lesson, techStack, batchSlots,
                concatPrompts(rows), seen, ask, PaperTier.ofTier(paper.getTier()));
        return transactionTemplate.execute(status ->
                savePaperBatch(paper, result, paper.getTargetQuestionCount()));
    }

    /** Submit one fixed paper; weighted item scores sum to 0-100. */
    public GrammarDtos.PaperAttemptsResponse submitPaper(Long userId, Long paperId,
                                                         GrammarDtos.AttemptsRequest request) {
        Paper initial = requirePaper(paperId);
        GrammarTopic topic = requireTopic(initial);
        Map<Long, GrammarProgress> progress = progressRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(GrammarProgress::getTopicId, Function.identity()));
        PrereqGraph graph = loadPrereqGraph(topicRepository.findByPublishedTrueOrderByWorldOrderAscSortOrderAsc());
        GrammarProgress topicProgress = progress.get(topic.getId());
        GrammarDtos.TopicDto topicDto = toTopicDto(topic, topicProgress, graph, progress);
        if (topicDto.locked()) {
            throw ApiException.forbidden("TOPIC_LOCKED", "请先完成前置语法节点");
        }

        PaperContext context = paperContext(userId, topic, topicDto, initial);
        Paper paper = context.target();
        if (!context.summary().unlocked()) {
            throw ApiException.forbidden("PAPER_LOCKED", context.summary().lockedReason());
        }
        if (!PaperStatus.READY.name().equals(paper.getStatus())) {
            throw ApiException.conflict("PAPER_NOT_READY", "试卷还在组卷中，请稍后再试");
        }
        List<PaperItem> items = paperItems(paper.getId());
        if (items.isEmpty()) {
            throw ApiException.badRequest("PAPER_EMPTY", "这张试卷还没有题目");
        }
        Map<Long, Question> questions = questionsById(items);
        if (questions.size() < items.size()) {
            throw ApiException.badRequest("PAPER_BROKEN", "试卷题目缺失，请联系管理员");
        }
        List<PoolExercise> exercises = items.stream()
                .map(item -> toPoolExercise(questions.get(item.getQuestionId())))
                .toList();

        Map<String, String> submitted = new LinkedHashMap<>();
        for (GrammarDtos.AttemptAnswer answer : request.answers()) {
            if (submitted.putIfAbsent(answer.exerciseId(), answer.answer()) != null) {
                throw ApiException.badRequest("DUPLICATE_ANSWER", "同一道题提交了多次答案");
            }
        }
        Set<String> expected = exercises.stream().map(PoolExercise::id).collect(Collectors.toSet());
        if (!expected.equals(submitted.keySet())) {
            throw ApiException.badRequest("EXERCISE_SET_CHANGED", "试卷内容与提交不一致，请刷新后重新作答");
        }
        if (submitted.size() != items.size()) {
            throw ApiException.badRequest("INCOMPLETE_PAPER", "请完成整张试卷后再提交");
        }

        List<GradedItem> graded = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            graded.add(new GradedItem(items.get(i), exercises.get(i)));
        }
        // Open answers go to the AI judge before anything is written: a judge
        // failure fails the whole submission and the client can retry with its
        // typed answers still in place.
        Map<String, GrammarGenDtos.JudgeVerdict> verdicts =
                gradeSubjective(userId, topic, exercises, submitted);
        return transactionTemplate.execute(status -> persistPaperSubmission(
                userId, topic, paper, context.papers(), context.best(), context.tags(),
                graded, submitted, verdicts));
    }

    /** Attempts, progress update and response building — runs inside one short transaction. */
    private GrammarDtos.PaperAttemptsResponse persistPaperSubmission(
            Long userId,
            GrammarTopic topic,
            Paper paper,
            List<Paper> papers,
            Map<Long, Double> bestBefore,
            Map<Long, ReadingTag> tags,
            List<GradedItem> graded,
            Map<String, String> submitted,
            Map<String, GrammarGenDtos.JudgeVerdict> verdicts) {
        List<GrammarDtos.ExerciseResult> results = new ArrayList<>();
        List<QuestionAttempt> attempts = new ArrayList<>();
        int correct = 0;
        int score = 0;
        for (GradedItem gradedItem : graded) {
            String answer = submitted.get(gradedItem.exercise().id());
            boolean subjective = isSubjective(gradedItem.exercise().type());
            GrammarGenDtos.JudgeVerdict verdict = subjective ? verdicts.get(gradedItem.exercise().id()) : null;
            boolean isCorrect = subjective
                    ? verdict != null && Boolean.TRUE.equals(verdict.correct())
                    : normalize(answer).equals(normalize(gradedItem.exercise().answer()));
            int awarded = isCorrect ? gradedItem.item().getPoints() : 0;
            if (isCorrect) {
                correct++;
            }
            score += awarded;

            QuestionAttempt attempt = new QuestionAttempt();
            attempt.setUserId(userId);
            attempt.setDomain(Question.DOMAIN_GRAMMAR);
            attempt.setTopicId(topic.getId());
            attempt.setQuestionKey(gradedItem.exercise().id());
            attempt.setMode(MODE_PAPER);
            attempt.setAnswer(answer);
            attempt.setCorrect(isCorrect);
            attempt.setPaperId(paper.getId());
            attempts.add(attempt);

            results.add(new GrammarDtos.ExerciseResult(
                    gradedItem.exercise().id(),
                    gradedItem.exercise().prompt(),
                    isCorrect,
                    answer,
                    gradedItem.exercise().answer(),
                    subjective
                            ? subjectiveFeedback(gradedItem.exercise(), verdict)
                            : gradedItem.exercise().explanation(),
                    optionNotesMap(gradedItem.exercise()),
                    gradedItem.item().getPoints(),
                    awarded
            ));
        }

        // Every row of this submission carries the same whole-paper score; the
        // per-paper best is max(paper_score) over the append-only ledger.
        BigDecimal paperScore = BigDecimal.valueOf(score).setScale(2, RoundingMode.HALF_UP);
        attempts.forEach(attempt -> attempt.setPaperScore(paperScore));
        attemptRepository.saveAll(attempts);

        Map<Long, Double> best = new HashMap<>(bestBefore);
        best.merge(paper.getId(), (double) score, Math::max);
        double bestThisPaper = best.getOrDefault(paper.getId(), (double) score);

        int total = graded.size();
        double paperAverage = averageBest(papers, best);
        GrammarProgress progress = progressValue(topic, userId);
        double previousMastery = progress.getMasteryScore() == null ? 0 : progress.getMasteryScore().doubleValue();
        double previousBoss = progress.getBossScore() == null ? 0 : progress.getBossScore().doubleValue();
        boolean wasMastered = progress.getStatus() == GrammarStatus.MASTERED;
        double mastery = Math.max(previousMastery, paperAverage);
        double bossScore = Math.max(previousBoss, best.values().stream()
                .mapToDouble(Double::doubleValue).max().orElse(0));
        boolean passed = score >= PASS_SCORE;
        boolean allPassed = allTiersPassed(papers, best);
        boolean mastered = wasMastered || allPassed;

        progress.setBossScore(BigDecimal.valueOf(bossScore).setScale(2, RoundingMode.HALF_UP));
        progress.setMasteryScore(BigDecimal.valueOf(mastery).setScale(2, RoundingMode.HALF_UP));
        progress.setStatus(mastered ? GrammarStatus.MASTERED : GrammarStatus.IN_PROGRESS);
        progress.setNextReviewAt(Instant.now().plus(mastered ? 3 : 1, ChronoUnit.DAYS));
        progress.setAttempts(progress.getAttempts() + total);
        progress.setCorrectCount(progress.getCorrectCount() + correct);
        progress.setLastPracticedAt(Instant.now());
        progress.setLastBossIds(writeJson(graded.stream().map(item -> item.exercise().id()).toList()));
        progress.setLastBossAt(Instant.now());
        progressRepository.save(progress);

        boolean newlyMastered = !wasMastered && mastered;
        GrammarDtos.TopicDto next = newlyMastered ? nextTopic(userId).orElse(null) : null;
        Paper nextPaper = passed
                ? papers.stream().filter(candidate -> candidate.getTier() == paper.getTier() + 1)
                        .findFirst().orElse(null)
                : null;
        return new GrammarDtos.PaperAttemptsResponse(
                paper.getId(),
                total,
                correct,
                round(score),
                round(bestThisPaper),
                round(mastery),
                PASS_SCORE,
                passed,
                progress.getStatus().name(),
                allPassed,
                nextPaper == null ? null : nextPaper.getId(),
                nextPaper == null ? null : paperTitle(nextPaper, tags),
                newlyMastered && next != null,
                next == null ? null : next.slug(),
                results
        );
    }

    private GrammarProgress progressValue(GrammarTopic topic, Long userId) {
        return progressRepository.findByUserIdAndTopicId(userId, topic.getId())
                .orElseGet(() -> {
                    GrammarProgress created = new GrammarProgress();
                    created.setUserId(userId);
                    created.setTopicId(topic.getId());
                    return created;
                });
    }

    private double averageBest(List<Paper> papers, Map<Long, Double> best) {
        double sum = 0;
        for (PaperTier tier : PaperTier.values()) {
            Paper paper = papers.stream().filter(candidate -> candidate.getTier() == tier.tier())
                    .findFirst().orElse(null);
            sum += paper == null ? 0 : best.getOrDefault(paper.getId(), 0.0);
        }
        return sum / PaperTier.values().length;
    }

    private boolean allTiersPassed(List<Paper> papers, Map<Long, Double> best) {
        for (PaperTier tier : PaperTier.values()) {
            boolean tierPassed = papers.stream()
                    .filter(paper -> paper.getTier() == tier.tier())
                    .anyMatch(paper -> best.getOrDefault(paper.getId(), 0.0) >= PASS_SCORE);
            if (!tierPassed) {
                return false;
            }
        }
        return true;
    }

    @Transactional(readOnly = true)
    public Optional<GrammarDtos.TopicDto> nextTopic(Long userId) {
        GrammarDtos.GrammarPathResponse path = path(userId);
        for (GrammarDtos.WorldDto world : path.worlds()) {
            for (GrammarDtos.TopicDto topic : world.topics()) {
                if (!topic.locked() && !topic.completed()) {
                    return Optional.of(topic);
                }
            }
        }
        return Optional.empty();
    }

    // ------------------------------------------------------------------
    // Paper persistence helpers
    // ------------------------------------------------------------------

    private PaperContext paperContext(Long userId, GrammarTopic topic, GrammarDtos.TopicDto topicDto,
                                      Paper target) {
        List<Paper> papers = ensurePapers(topic);
        ensureSeedFallback(topic, papers);
        Paper current = papers.stream()
                .filter(paper -> paper.getId().equals(target.getId()))
                .findFirst().orElse(target);
        Map<Long, Double> best = bestScores(userId, topic.getId());
        Map<Integer, Paper> byTier = papers.stream()
                .collect(Collectors.toMap(Paper::getTier, Function.identity(), (a, b) -> a));
        Map<Long, ReadingTag> tags = tagsOf(papers);
        GrammarDtos.PaperSummaryDto summary = toPaperSummary(current, byTier, best, tags, topicDto.completed());
        return new PaperContext(papers, best, tags, current, summary);
    }

    private List<Paper> ensurePapers(GrammarTopic topic) {
        List<Paper> existing = paperRepository.findByPaperTypeAndOwnerTypeAndOwnerIdAndDeletedOrderByTierAsc(
                Paper.TYPE_GRAMMAR_CHALLENGE, Paper.OWNER_GRAMMAR_TOPIC, topic.getId(), 0);
        if (existing.size() >= PaperTier.values().length) {
            return existing;
        }
        Map<String, ReadingTag> tags = difficultyTags();
        Set<Integer> tiers = existing.stream().map(Paper::getTier).collect(Collectors.toSet());
        for (PaperTier tier : PaperTier.values()) {
            if (tiers.contains(tier.tier())) {
                continue;
            }
            ReadingTag tag = tags.get(tier.code());
            Paper paper = new Paper();
            paper.setPaperType(Paper.TYPE_GRAMMAR_CHALLENGE);
            paper.setOwnerType(Paper.OWNER_GRAMMAR_TOPIC);
            paper.setOwnerId(topic.getId());
            paper.setTitle(tag.getName());
            paper.setTier(tier.tier());
            paper.setDifficultyTagId(tag.getId());
            paper.setTotalPoints(PaperProfiles.TOTAL_POINTS);
            paper.setTargetQuestionCount(PaperProfiles.questionCount(tier));
            paper.setStatus(PaperStatus.PENDING.name());
            paper.setSource(Paper.SOURCE_AI);
            paperRepository.save(paper);
        }
        return paperRepository.findByPaperTypeAndOwnerTypeAndOwnerIdAndDeletedOrderByTierAsc(
                Paper.TYPE_GRAMMAR_CHALLENGE, Paper.OWNER_GRAMMAR_TOPIC, topic.getId(), 0);
    }

    /** Managed difficulty tags, self-healing if the seeded rows are missing or renamed. */
    private Map<String, ReadingTag> difficultyTags() {
        Map<String, ReadingTag> byCode = new HashMap<>();
        for (ReadingTag tag : tagRepository.findByDeletedAndTagGroupOrderBySortOrderAscIdAsc(
                0, TagGroup.PAPER_DIFFICULTY.name())) {
            if (tag.getTagCode() != null) {
                byCode.put(tag.getTagCode(), tag);
            }
        }
        for (PaperTier tier : PaperTier.values()) {
            if (byCode.containsKey(tier.code())) {
                continue;
            }
            ReadingTag tag = tagRepository.findByNameAndDeleted(tier.defaultTitle(), 0).orElse(null);
            if (tag == null) {
                tag = new ReadingTag();
                tag.setName(tier.defaultTitle());
                tag.setSortOrder(tier.tier() * 10);
            }
            tag.setTagGroup(TagGroup.PAPER_DIFFICULTY.name());
            tag.setTagCode(tier.code());
            tag = tagRepository.save(tag);
            byCode.put(tier.code(), tag);
        }
        return byCode;
    }

    /**
     * Offline fallback: without a working AI, the basic paper is the available seed
     * MCQs, scaled to 100 points. It is persisted once and then fixed like any other
     * paper; it is never upgraded in place.
     */
    private void ensureSeedFallback(GrammarTopic topic, List<Paper> papers) {
        if (aiConfigured()) {
            return;
        }
        Paper basic = papers.stream().filter(paper -> paper.getTier() == PaperTier.BASIC.tier())
                .findFirst().orElse(null);
        if (basic == null || basic.getQuestionCount() > 0
                || PaperStatus.READY.name().equals(basic.getStatus())) {
            return;
        }
        List<Question> seeds = topicRows(topic.getId()).stream()
                .filter(row -> SOURCE_SEED.equals(row.getSource()))
                .limit(3)
                .toList();
        if (seeds.isEmpty()) {
            return;
        }
        List<PaperItem> items = new ArrayList<>();
        int seq = 1;
        for (Question seed : seeds) {
            PaperItem item = new PaperItem();
            item.setPaperId(basic.getId());
            item.setQuestionId(seed.getId());
            item.setSeqNo(seq++);
            item.setDifficulty(QuestionDifficulty.fromLevel(seed.getLevel()).name());
            item.setHardWordsJson("[]");
            items.add(paperItemRepository.save(item));
        }
        markPaperReady(basic, items, true);
    }

    private Map<Long, Double> bestScores(Long userId, Long topicId) {
        Map<Long, Double> best = new HashMap<>();
        for (QuestionAttemptRepository.PaperBestScore row : attemptRepository.findBestPaperScores(
                userId, Question.DOMAIN_GRAMMAR, topicId)) {
            if (row.getPaperId() != null && row.getScore() != null) {
                best.merge(row.getPaperId(), row.getScore().doubleValue(), Math::max);
            }
        }
        return best;
    }

    private Map<Long, ReadingTag> tagsOf(List<Paper> papers) {
        List<Long> ids = papers.stream().map(Paper::getDifficultyTagId).distinct().toList();
        return tagRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(ReadingTag::getId, Function.identity(), (a, b) -> a));
    }

    private GrammarDtos.PaperSummaryDto toPaperSummary(Paper paper, Map<Integer, Paper> byTier,
                                                       Map<Long, Double> best,
                                                       Map<Long, ReadingTag> tags, boolean mastered) {
        Double bestScore = best.get(paper.getId());
        boolean passed = bestScore != null && bestScore >= PASS_SCORE;
        Paper previous = byTier.get(paper.getTier() - 1);
        boolean unlocked = mastered || paper.getTier() == PaperTier.BASIC.tier()
                || (previous != null && best.getOrDefault(previous.getId(), 0.0) >= PASS_SCORE);
        String lockedReason = unlocked ? null
                : "先通过" + paperTitle(previous, tags) + "（" + PASS_SCORE + " 分）";
        ReadingTag tag = tags.get(paper.getDifficultyTagId());
        return new GrammarDtos.PaperSummaryDto(
                paper.getId(),
                paper.getTier(),
                paperTitle(paper, tags),
                tag == null ? null : new GrammarDtos.DifficultyTagDto(tag.getId(), tag.getName(), tag.getTagCode()),
                paper.getTotalPoints(),
                paper.getQuestionCount(),
                paper.getTargetQuestionCount(),
                paper.getBasicCount(),
                paper.getMediumCount(),
                paper.getComplexCount(),
                paper.getHardWordCount(),
                paper.getStatus(),
                paper.getSource(),
                bestScore == null ? null : round(bestScore),
                passed,
                unlocked,
                lockedReason
        );
    }

    private String paperTitle(Paper paper, Map<Long, ReadingTag> tags) {
        if (paper == null) {
            return "上一张试卷";
        }
        ReadingTag tag = tags.get(paper.getDifficultyTagId());
        return tag == null ? paper.getTitle() : tag.getName();
    }

    private GrammarDtos.PaperTopicDto toPaperTopic(GrammarDtos.TopicDto topic) {
        return new GrammarDtos.PaperTopicDto(
                topic.id(), topic.slug(), topic.title(), topic.cefrLevel(),
                topic.summary(), topic.status(), topic.mastery());
    }

    private List<GrammarDtos.PaperExerciseDto> toPaperExercises(Paper paper) {
        List<PaperItem> items = paperItems(paper.getId());
        Map<Long, Question> questions = questionsById(items);
        List<GrammarDtos.PaperExerciseDto> exercises = new ArrayList<>();
        for (PaperItem item : items) {
            Question question = questions.get(item.getQuestionId());
            if (question == null) {
                continue;
            }
            exercises.add(new GrammarDtos.PaperExerciseDto(
                    question.getQuestionKey(),
                    question.getType(),
                    question.getPrompt(),
                    readStringList(question.getOptionsJson()),
                    question.getSkill(),
                    question.getLevel(),
                    item.getDifficulty(),
                    item.getPoints(),
                    question.getSource()
            ));
        }
        return exercises;
    }

    private List<PaperItem> paperItems(Long paperId) {
        return paperItemRepository.findByPaperIdAndDeletedOrderBySeqNoAsc(paperId, 0);
    }

    private Map<Long, Question> questionsById(List<PaperItem> items) {
        List<Long> ids = items.stream().map(PaperItem::getQuestionId).distinct().toList();
        return questionRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity(), (a, b) -> a));
    }

    private List<PaperProfiles.Slot> remainingSlots(Paper paper, List<PaperItem> items) {
        List<PaperProfiles.Slot> remaining =
                new ArrayList<>(PaperProfiles.slots(PaperTier.ofTier(paper.getTier())));
        Map<Long, Question> questions = questionsById(items);
        for (PaperItem item : items) {
            Question question = questions.get(item.getQuestionId());
            String type = question == null ? TYPE_MCQ : question.getType();
            QuestionDifficulty difficulty = difficultyOf(item);
            for (int i = 0; i < remaining.size(); i++) {
                PaperProfiles.Slot slot = remaining.get(i);
                if (slot.type().equals(type) && slot.difficulty() == difficulty) {
                    remaining.remove(i);
                    break;
                }
            }
        }
        return remaining;
    }

    private QuestionDifficulty difficultyOf(PaperItem item) {
        try {
            return QuestionDifficulty.valueOf(item.getDifficulty());
        } catch (IllegalArgumentException | NullPointerException ex) {
            return QuestionDifficulty.BASIC;
        }
    }

    private void markPaperReady(Paper paper, List<PaperItem> items, boolean seed) {
        Map<Long, Question> questions = questionsById(items);
        List<String> types = items.stream().map(item -> {
            Question question = questions.get(item.getQuestionId());
            return question == null ? TYPE_MCQ : question.getType();
        }).toList();
        List<Integer> points = PaperProfiles.allocatePoints(types);
        Set<String> hardWords = new LinkedHashSet<>();
        int basic = 0;
        int medium = 0;
        int complex = 0;
        for (int i = 0; i < items.size(); i++) {
            PaperItem item = items.get(i);
            item.setPoints(points.get(i));
            paperItemRepository.save(item);
            switch (difficultyOf(item)) {
                case BASIC -> basic++;
                case MEDIUM -> medium++;
                case COMPLEX -> complex++;
            }
            readStringList(item.getHardWordsJson()).stream()
                    .map(word -> word.toLowerCase(Locale.ROOT))
                    .forEach(hardWords::add);
        }
        paper.setQuestionCount(items.size());
        paper.setBasicCount(basic);
        paper.setMediumCount(medium);
        paper.setComplexCount(complex);
        paper.setHardWordCount(hardWords.size());
        paper.setStatus(PaperStatus.READY.name());
        paper.setSource(seed ? Paper.SOURCE_SEED : Paper.SOURCE_AI);
        if (seed) {
            paper.setTargetQuestionCount(items.size());
        }
        paperRepository.save(paper);
    }

    private GrammarDtos.PaperGenerateResponse currentPaperState(Paper paper, int added) {
        return new GrammarDtos.PaperGenerateResponse(
                paper.getProvider(),
                paper.getModel(),
                paper.getPromptVersion(),
                added,
                paper.getQuestionCount(),
                paper.getTargetQuestionCount(),
                paper.getStatus()
        );
    }

    private GrammarDtos.PaperGenerateResponse savePaperBatch(Paper paper, GenerationResult result, int target) {
        int nextSeq = paperItems(paper.getId()).size() + 1;
        for (AcceptedCandidate candidate : result.candidates()) {
            Question entity = new Question();
            entity.setQuestionKey(candidate.exercise().id());
            entity.setDomain(Question.DOMAIN_GRAMMAR);
            entity.setTopicId(paper.getOwnerId());
            entity.setPool(POOL_PAPER);
            entity.setType(candidate.exercise().type());
            entity.setSkill(candidate.exercise().skill());
            entity.setLevel(candidate.exercise().level());
            entity.setPrompt(candidate.exercise().prompt());
            entity.setOptionsJson(writeJson(candidate.exercise().options()));
            entity.setAnswer(candidate.exercise().answer());
            entity.setExplanation(candidate.exercise().explanation());
            entity.setOptionNotesJson(writeJson(candidate.exercise().optionNotes()));
            entity.setSource(SOURCE_AI);
            entity.setPromptVersion(result.promptVersion());
            entity.setProvider(result.provider());
            entity.setModel(result.model());
            entity = questionRepository.save(entity);

            PaperItem item = new PaperItem();
            item.setPaperId(paper.getId());
            item.setQuestionId(entity.getId());
            item.setSeqNo(nextSeq++);
            item.setDifficulty(candidate.slot().difficulty().name());
            item.setHardWordsJson(writeJson(candidate.exercise().hardWords()));
            paperItemRepository.save(item);
        }

        List<PaperItem> items = paperItems(paper.getId());
        paper.setQuestionCount(items.size());
        paper.setProvider(result.provider());
        paper.setModel(result.model());
        paper.setPromptVersion(result.promptVersion());
        if (items.size() >= target) {
            markPaperReady(paper, items, false);
        } else {
            paper.setStatus(PaperStatus.PARTIAL.name());
            paperRepository.save(paper);
        }
        return currentPaperState(paper, result.candidates().size());
    }

    // ------------------------------------------------------------------
    // AI generation
    // ------------------------------------------------------------------

    private GenerationResult generateBatch(Long userId, GrammarTopic topic, GrammarLesson lesson,
                                          String techStack, List<PaperProfiles.Slot> slots,
                                          String existing, Set<String> seen, int ask, PaperTier tier) {
        GrammarGenDtos.ExerciseGenResponse generated = aiGateway.generateGrammarExercises(userId, Map.of(
                "point", topic.getTitle() + " — " + topic.getSummary(),
                "level", topic.getCefrLevel() == null ? "A2" : topic.getCefrLevel(),
                "tier", tier.name(),
                "count", String.valueOf(ask),
                "slots", PaperProfiles.slotsJson(slots),
                "hardWords", PaperProfiles.hardWordHint(tier),
                "techStack", techStack,
                "existing", existing,
                "context", lessonContext(lesson)));

        List<PaperProfiles.Slot> remaining = new ArrayList<>(slots);
        List<AcceptedCandidate> accepted = new ArrayList<>();
        for (GrammarGenDtos.GenExercise raw : generated.exercises()) {
            Optional<PoolExercise> validated = validateGenerated(raw);
            if (validated.isEmpty()) {
                continue;
            }
            PoolExercise item = validated.get();
            if (!seen.add(normalizePrompt(item.prompt()))) {
                continue;
            }
            QuestionDifficulty difficulty = QuestionDifficulty.fromLevel(item.level());
            Optional<PaperProfiles.Slot> matched = takeSlot(remaining, item.type(), difficulty);
            if (matched.isEmpty()) {
                continue;
            }
            accepted.add(new AcceptedCandidate(item, matched.get()));
            if (accepted.size() >= ask) {
                break;
            }
        }
        if (accepted.isEmpty()) {
            throw ApiException.unavailable("AI 出题质量不达标，请重试");
        }
        return new GenerationResult(accepted, generated.provider(), generated.model(),
                generated.promptVersion());
    }

    private Optional<PaperProfiles.Slot> takeSlot(List<PaperProfiles.Slot> remaining, String type,
                                                  QuestionDifficulty difficulty) {
        for (int i = 0; i < remaining.size(); i++) {
            PaperProfiles.Slot slot = remaining.get(i);
            if (slot.type().equals(type) && slot.difficulty() == difficulty) {
                remaining.remove(i);
                return Optional.of(slot);
            }
        }
        return Optional.empty();
    }

    private Optional<PoolExercise> validateGenerated(GrammarGenDtos.GenExercise raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String type = raw.type() == null ? TYPE_MCQ : raw.type().trim().toUpperCase(Locale.ROOT);
        String prompt = truncate(raw.prompt(), 500);
        if (prompt.isBlank()) {
            return Optional.empty();
        }
        String explanation = truncate(raw.explanation(), 2000);
        Integer level = raw.level() == null ? null : Math.max(1, Math.min(4, raw.level()));
        List<String> hardWords = safeHardWords(raw.hardWords(), prompt);
        if (QuestionType.SUBJECTIVE.contains(type)) {
            return validateGeneratedSubjective(raw, type, prompt, explanation, level, hardWords);
        }
        if (!TYPE_MCQ.equals(type)) {
            return Optional.empty();
        }
        List<String> options = raw.options() == null ? List.of() : raw.options().stream()
                .filter(Objects::nonNull)
                .map(this::stripOptionPrefix)
                .map(option -> truncate(option, 300))
                .filter(option -> !option.isBlank())
                .distinct()
                .toList();
        if (options.size() != 4) {
            return Optional.empty();
        }
        String answer = canonicalAnswer(raw.answer(), options);
        if (answer.isEmpty()) {
            return Optional.empty();
        }
        if (explanation.isBlank()) {
            return Optional.empty();
        }
        List<String> notes = raw.optionNotes() == null ? List.of() : raw.optionNotes().stream()
                .map(note -> truncate(note, 500))
                .toList();
        if (notes.size() != options.size() || notes.stream().anyMatch(String::isBlank)) {
            return Optional.empty();
        }
        return Optional.of(new PoolExercise(
                "ai-" + UUID.randomUUID(),
                TYPE_MCQ,
                prompt,
                options,
                answer,
                explanation,
                notes,
                normalizeSkill(raw.skill()),
                level,
                SOURCE_AI,
                POOL_PAPER,
                hardWords
        ));
    }

    /**
     * Open (typed-answer) items need only a prompt plus a model answer: the model
     * answer feeds the exercise-judge call, so an item without one is unusable.
     * Options must be empty — a "TRANSFORM" that still carries 4 options is the
     * model hedging, not the item we asked for.
     */
    private Optional<PoolExercise> validateGeneratedSubjective(GrammarGenDtos.GenExercise raw, String type,
                                                               String prompt, String explanation,
                                                               Integer level, List<String> hardWords) {
        if (raw.options() != null && !raw.options().isEmpty()) {
            return Optional.empty();
        }
        String reference = truncate(raw.answer(), 800);
        if (reference.isBlank() || explanation.isBlank()) {
            return Optional.empty();
        }
        String skill = normalizeSkill(raw.skill());
        return Optional.of(new PoolExercise(
                "ai-" + UUID.randomUUID(),
                type,
                prompt,
                List.of(),
                reference,
                explanation,
                List.of(),
                skill == null ? "use" : skill,
                level,
                SOURCE_AI,
                POOL_PAPER,
                hardWords
        ));
    }

    /** Hard words must actually appear in the prompt; invalid labels are dropped. */
    private List<String> safeHardWords(List<String> raw, String prompt) {
        if (raw == null) {
            return List.of();
        }
        String haystack = prompt.toLowerCase(Locale.ROOT);
        return raw.stream()
                .filter(Objects::nonNull)
                .map(String::strip)
                .filter(word -> !word.isBlank() && word.length() <= 40)
                .filter(word -> haystack.contains(word.toLowerCase(Locale.ROOT)))
                .distinct()
                .limit(3)
                .toList();
    }

    // ------------------------------------------------------------------
    // Grading
    // ------------------------------------------------------------------

    /** Open items (rewrite / translate / make-a-sentence): the learner types an
     *  English sentence and the exercise-judge AI call grades it against a reference. */
    private static boolean isSubjective(String type) {
        return QuestionType.isSubjective(type);
    }

    /**
     * One exercise-judge call for all open items of a submission; returns verdicts
     * keyed by exercise id. MCQ-only submissions skip the network entirely.
     */
    private Map<String, GrammarGenDtos.JudgeVerdict> gradeSubjective(
            Long userId, GrammarTopic topic, List<PoolExercise> graded, Map<String, String> submitted) {
        List<PoolExercise> subjective = graded.stream()
                .filter(exercise -> isSubjective(exercise.type()))
                .toList();
        if (subjective.isEmpty()) {
            return Map.of();
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i < subjective.size(); i++) {
            PoolExercise exercise = subjective.get(i);
            items.add(Map.of(
                    "index", i,
                    "type", exercise.type(),
                    "prompt", exercise.prompt(),
                    "reference", exercise.answer(),
                    "answer", submitted.getOrDefault(exercise.id(), "")));
        }
        String itemsJson;
        try {
            itemsJson = objectMapper.writeValueAsString(items);
        } catch (Exception ex) {
            throw ApiException.badRequest("INVALID_ANSWER", "答案格式不正确");
        }
        GrammarGenDtos.JudgePayload payload = aiGateway.judgeGrammarAnswers(userId, Map.of(
                "point", topic.getTitle() + " — " + topic.getSummary(),
                "items", itemsJson));

        Map<String, GrammarGenDtos.JudgeVerdict> byExercise = new HashMap<>();
        if (payload.verdicts() != null) {
            for (GrammarGenDtos.JudgeVerdict verdict : payload.verdicts()) {
                if (verdict == null || verdict.index() == null
                        || verdict.index() < 0 || verdict.index() >= subjective.size()) {
                    continue;
                }
                byExercise.putIfAbsent(subjective.get(verdict.index()).id(), verdict);
            }
        }
        return byExercise;
    }

    private String subjectiveFeedback(PoolExercise exercise, GrammarGenDtos.JudgeVerdict verdict) {
        if (verdict == null) {
            return "AI 未返回本题的判定，本题按未答对计，可直接参考答案：" + exercise.answer();
        }
        String feedback = verdict.feedback() == null ? "" : verdict.feedback().strip();
        return feedback.isEmpty() ? exercise.explanation() : feedback;
    }

    private Map<String, String> optionNotesMap(PoolExercise exercise) {
        Map<String, String> notes = new LinkedHashMap<>();
        for (int i = 0; i < exercise.options().size() && i < exercise.optionNotes().size(); i++) {
            String note = exercise.optionNotes().get(i);
            if (note != null && !note.isBlank()) {
                notes.put(exercise.options().get(i), note);
            }
        }
        return notes;
    }

    private GrammarDtos.HistoryDto buildHistory(Long userId, Long topicId, GrammarProgress progress) {
        long attempts = progress == null || progress.getAttempts() == 0 ? 0 : progress.getAttempts();
        long correct = progress == null ? 0 : progress.getCorrectCount();
        Double bossScore = progress == null || progress.getBossScore() == null
                ? null : progress.getBossScore().doubleValue();
        Instant lastPracticedAt = progress == null ? null : progress.getLastPracticedAt();

        List<QuestionAttempt> latestWrong = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (QuestionAttempt attempt : attemptRepository
                .findTop30ByUserIdAndDomainAndTopicIdOrderByIdDesc(userId, Question.DOMAIN_GRAMMAR, topicId)) {
            if (!seen.add(attempt.getQuestionKey())) {
                continue;
            }
            // Latest attempt wins: answering a question correctly later resolves it,
            // so the review list does not keep showing questions already fixed.
            if (attempt.isCorrect()) {
                continue;
            }
            latestWrong.add(attempt);
            if (latestWrong.size() >= RECENT_WRONG_LIMIT) {
                break;
            }
        }
        Map<String, Question> byKey = new HashMap<>();
        if (!latestWrong.isEmpty()) {
            List<String> keys = latestWrong.stream().map(QuestionAttempt::getQuestionKey).distinct().toList();
            questionRepository.findByDomainAndDeletedAndQuestionKeyIn(Question.DOMAIN_GRAMMAR, 0, keys)
                    .forEach(row -> byKey.put(row.getQuestionKey(), row));
        }
        List<GrammarDtos.WrongAnswerDto> recentWrong = new ArrayList<>();
        for (QuestionAttempt attempt : latestWrong) {
            Question question = byKey.get(attempt.getQuestionKey());
            if (question == null) {
                continue;
            }
            recentWrong.add(new GrammarDtos.WrongAnswerDto(
                    question.getQuestionKey(), question.getPrompt(), attempt.getAnswer(), question.getAnswer()));
        }
        return new GrammarDtos.HistoryDto(attempts, correct, lastPracticedAt, bossScore, recentWrong);
    }

    // ------------------------------------------------------------------
    // Topic graph helpers (unchanged core)
    // ------------------------------------------------------------------

    /**
     * Prerequisite graph loaded from grammar_topic_edge: downIds keyed by the dependent
     * (up) topic, plus id→slug for rendering. grammar_topic.prerequisites is no longer read.
     * With app.grammar.enforce-prerequisites=false the edges express the recommended
     * learning order and drive the knowledge tree only; they do not gate entry.
     */
    private record PrereqGraph(Map<Long, List<Long>> downIdsByUpId, Map<Long, String> slugById) {
    }

    private PrereqGraph loadPrereqGraph(List<GrammarTopic> topics) {
        Map<Long, String> slugById = topics.stream()
                .collect(Collectors.toMap(GrammarTopic::getId, GrammarTopic::getSlug));
        Map<Long, List<Long>> downIdsByUpId = new HashMap<>();
        for (GrammarTopicEdge edge : edgeRepository.findByDeleted(0)) {
            downIdsByUpId.computeIfAbsent(edge.getUpTopicId(), key -> new ArrayList<>())
                    .add(edge.getDownTopicId());
        }
        return new PrereqGraph(downIdsByUpId, slugById);
    }

    private GrammarDtos.TopicDto toTopicDto(GrammarTopic topic,
                                            GrammarProgress progress,
                                            PrereqGraph graph,
                                            Map<Long, GrammarProgress> progressById) {
        List<Long> prereqIds = graph.downIdsByUpId().getOrDefault(topic.getId(), List.of());
        List<String> prerequisites = prereqIds.stream()
                .map(graph.slugById()::get)
                .filter(Objects::nonNull)
                .toList();
        boolean prerequisiteMet = prereqIds.stream().allMatch(id -> {
            if (!graph.slugById().containsKey(id)) {
                return true; // unpublished prerequisite: unearnable, so never gate on it
            }
            GrammarProgress prerequisiteProgress = progressById.get(id);
            return prerequisiteProgress != null
                    && prerequisiteProgress.getStatus() == GrammarStatus.MASTERED;
        });
        GrammarStatus status;
        if (progress != null && progress.getStatus() == GrammarStatus.MASTERED) {
            status = GrammarStatus.MASTERED;
        } else if (progress != null && progress.getStatus() == GrammarStatus.IN_PROGRESS) {
            status = GrammarStatus.IN_PROGRESS;
        } else if (!enforcePrerequisites || prereqIds.isEmpty() || prerequisiteMet) {
            status = GrammarStatus.AVAILABLE;
        } else {
            status = GrammarStatus.LOCKED;
        }
        double mastery = progress == null || progress.getMasteryScore() == null
                ? 0 : progress.getMasteryScore().doubleValue();
        return new GrammarDtos.TopicDto(
                topic.getId(),
                topic.getSlug(),
                topic.getTitle(),
                topic.getCefrLevel(),
                topic.getSummary(),
                status.name(),
                round(mastery),
                prerequisites,
                status == GrammarStatus.LOCKED,
                status == GrammarStatus.MASTERED,
                topic.getSortOrder(),
                progress == null ? null : progress.getNextReviewAt(),
                topic.getSource()
        );
    }

    /** All live grammar rows for one topic in the unified bank, insertion order. */
    private List<Question> topicRows(Long topicId) {
        return questionRepository
                .findByDomainAndTopicIdAndDeletedOrderByIdAsc(Question.DOMAIN_GRAMMAR, topicId, 0);
    }

    private GrammarTopic requireTopic(String slug) {
        return topicRepository.findBySlugAndPublishedTrue(slug)
                .orElseThrow(() -> ApiException.notFound("TOPIC_NOT_FOUND", "语法节点不存在"));
    }

    private GrammarTopic requireTopic(Paper paper) {
        if (!Paper.TYPE_GRAMMAR_CHALLENGE.equals(paper.getPaperType())
                || !Paper.OWNER_GRAMMAR_TOPIC.equals(paper.getOwnerType())) {
            throw ApiException.notFound("PAPER_NOT_FOUND", "试卷不存在");
        }
        return topicRepository.findById(paper.getOwnerId())
                .filter(GrammarTopic::isPublished)
                .orElseThrow(() -> ApiException.notFound("TOPIC_NOT_FOUND", "语法节点不存在"));
    }

    private Paper requirePaper(Long paperId) {
        return paperRepository.findById(paperId)
                .filter(paper -> paper.getDeleted() == 0)
                .orElseThrow(() -> ApiException.notFound("PAPER_NOT_FOUND", "试卷不存在"));
    }

    // ------------------------------------------------------------------
    // Validation / JSON helpers
    // ------------------------------------------------------------------

    private boolean isPlaceholderLesson(GrammarLesson lesson) {
        String content = lesson.getContentMd() == null ? "" : lesson.getContentMd().strip();
        return PLACEHOLDER_CONTENT_MD.strip().equals(content);
    }

    private String normalizeSkill(String skill) {
        if (skill == null) {
            return null;
        }
        String value = skill.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "recognize", "recognition" -> "recognize";
            case "form", "form-meaning" -> "form";
            case "use", "usage", "production" -> "use";
            default -> null;
        };
    }

    /** Strips only a real option label ("A. ", "B) ", ...), never a leading article. */
    private String stripOptionPrefix(String option) {
        return option == null ? "" : option.replaceFirst("^\\s*[A-Da-d]\\s*[.)、:]\\s*", "").trim();
    }

    private String canonicalAnswer(String rawAnswer, List<String> options) {
        if (rawAnswer == null) {
            return "";
        }
        String value = rawAnswer.trim();
        if (value.isEmpty()) {
            return "";
        }
        for (String option : options) {
            if (option.equalsIgnoreCase(value)) {
                return option;
            }
        }
        String candidate = value.replaceFirst("^[A-Da-d]\\s*[.)、:]\\s*", "").trim();
        for (String option : options) {
            if (option.equalsIgnoreCase(candidate)) {
                return option;
            }
        }
        if (value.length() == 1) {
            int index = Character.toUpperCase(value.charAt(0)) - 'A';
            if (index >= 0 && index < options.size()) {
                return options.get(index);
            }
        }
        return "";
    }

    private boolean aiConfigured() {
        var status = aiGateway.status();
        return status.configured() && !"mock".equalsIgnoreCase(status.provider());
    }

    private String techStackOf(LearnerProfile profile) {
        return String.join(", ", readJson(profile.getTechStack(), new TypeReference<List<String>>() {
        }, List.of()));
    }

    private String concatPrompts(List<Question> rows) {
        return rows.stream()
                .map(Question::getPrompt)
                .filter(Objects::nonNull)
                .limit(20)
                .map(prompt -> "- " + truncate(prompt, 200))
                .collect(Collectors.joining("\n"));
    }

    private String lessonContext(GrammarLesson lesson) {
        String content = truncate(lesson.getContentMd(), 3000);
        String examples = readJson(lesson.getExamplesJson(),
                new TypeReference<List<GrammarDtos.ExampleDto>>() {
                }, List.of()).stream()
                .limit(3)
                .map(example -> example.sentence() + " — " + example.translation())
                .collect(Collectors.joining("\n"));
        return content + "\n\nExamples:\n" + truncate(examples, 1200);
    }

    private String normalizePrompt(String prompt) {
        return prompt == null ? "" : prompt.trim().replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.strip();
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot serialize grammar exercise", ex);
        }
    }

    private List<String> readStringList(String json) {
        return readJson(json, new TypeReference<List<String>>() {
        }, List.of());
    }

    private double round(BigDecimal value) {
        return value == null ? 0 : value.setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    private double round(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    private <T> T readJson(String json, TypeReference<T> type, T fallback) {
        if (json == null || json.isBlank()) {
            return fallback;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private PoolExercise toPoolExercise(Question row) {
        return new PoolExercise(
                row.getQuestionKey(),
                row.getType(),
                row.getPrompt(),
                readStringList(row.getOptionsJson()),
                row.getAnswer(),
                row.getExplanation() == null ? "" : row.getExplanation(),
                readStringList(row.getOptionNotesJson()),
                row.getSkill(),
                row.getLevel(),
                row.getSource(),
                row.getPool(),
                List.of()
        );
    }

    private record GradedItem(PaperItem item, PoolExercise exercise) {
    }

    private record AcceptedCandidate(PoolExercise exercise, PaperProfiles.Slot slot) {
    }

    private record GenerationResult(
            List<AcceptedCandidate> candidates,
            String provider,
            String model,
            String promptVersion
    ) {
    }

    private record PaperContext(
            List<Paper> papers,
            Map<Long, Double> best,
            Map<Long, ReadingTag> tags,
            Paper target,
            GrammarDtos.PaperSummaryDto summary
    ) {
    }

    /** Unified in-memory question shape: both SEED and AI bank rows normalise into this. */
    private record PoolExercise(
            String id,
            String type,
            String prompt,
            List<String> options,
            String answer,
            String explanation,
            List<String> optionNotes,
            String skill,
            Integer level,
            String source,
            String pool,
            List<String> hardWords
    ) {
    }
}
