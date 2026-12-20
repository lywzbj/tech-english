package com.techenglish.exam;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import com.techenglish.concept.ConceptNode;
import com.techenglish.concept.ConceptNodeRepository;
import com.techenglish.concept.ConceptNodeType;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Exam paper lifecycle: CRUD against {@code exam_paper}, membership management
 * over {@code exam_paper_question} (score total recompute, owner-scoped reads)
 * and attempt bookkeeping (start / history). Grading itself lives in
 * {@link ExamGradingService}; AI import lives in {@link ExamImportService}.
 */
@Service
@RequiredArgsConstructor
public class ExamPaperService {

    private final ExamPaperRepository paperRepository;
    private final ExamPaperQuestionRepository linkRepository;
    private final ExamAttemptRepository attemptRepository;
    private final QuestionRepository questionRepository;
    private final ExamAttemptSnapshotService snapshotService;
    private final ConceptNodeRepository conceptNodeRepository;
    private final ObjectMapper objectMapper;

    public List<ExamApiDtos.TagDto> tags() {
        return java.util.Arrays.stream(ExamTag.values())
                .map(tag -> new ExamApiDtos.TagDto(tag.name(), tag.getLabel()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ExamApiDtos.PaperSummary> list(Long userId) {
        List<ExamPaper> papers = paperRepository.findByUserIdAndDeletedOrderByIdDesc(userId, 0);
        return toSummaries(userId, papers);
    }

    /** One page of live papers, newest first; size is clamped to 1..100. */
    @Transactional(readOnly = true)
    public ExamApiDtos.PaperPageResponse page(Long userId, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Page<ExamPaper> result = paperRepository.findPageByUserIdAndDeletedOrderByIdDesc(
                userId, 0, PageRequest.of(safePage, safeSize));
        return new ExamApiDtos.PaperPageResponse(
                toSummaries(userId, result.getContent()),
                result.getTotalElements(),
                safePage,
                safeSize);
    }

    private List<ExamApiDtos.PaperSummary> toSummaries(Long userId, List<ExamPaper> papers) {
        if (papers.isEmpty()) {
            return List.of();
        }
        List<Long> paperIds = papers.stream().map(ExamPaper::getId).toList();
        Map<Long, Long> questionCounts = linkRepository.findByExamPaperIdInAndDeleted(paperIds, 0).stream()
                .collect(Collectors.groupingBy(ExamPaperQuestion::getExamPaperId, Collectors.counting()));
        Map<Long, List<ExamAttempt>> history = attemptRepository
                .findByUserIdAndDeletedOrderByIdDesc(userId, 0).stream()
                .filter(attempt -> ExamAttempt.STATUS_SUBMITTED.equals(attempt.getStatus()))
                .collect(Collectors.groupingBy(ExamAttempt::getExamPaperId));
        Map<Long, String> conceptNames = conceptNames(papers.stream()
                .map(ExamPaper::getConceptNodeId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        return papers.stream()
                .map(paper -> {
                    List<ExamAttempt> attempts = history.getOrDefault(paper.getId(), List.of());
                    Long conceptId = paper.getConceptNodeId();
                    String conceptName = conceptId == null ? null : conceptNames.get(conceptId);
                    return toSummary(paper, conceptName,
                            questionCounts.getOrDefault(paper.getId(), 0L).intValue(),
                            attempts.size(),
                            bestScore(attempts));
                })
                .toList();
    }

    @Transactional
    public ExamApiDtos.PaperSummary create(Long userId, ExamApiDtos.PaperRequest request) {
        ExamTag tag = requireTag(request.tag());
        ExamPaper paper = new ExamPaper();
        paper.setUserId(userId);
        paper.setName(request.name().strip());
        paper.setTag(tag.name());
        paper.setConceptNodeId(resolveConceptNodeId(request.conceptNodeId(), null));
        paper.setDurationMinutes(request.durationMinutes());
        paper.setTotalScore(BigDecimal.ZERO);
        paperRepository.save(paper);
        return toSummary(paper, conceptName(paper.getConceptNodeId()), 0, 0, null);
    }

    @Transactional
    public ExamApiDtos.PaperSummary update(Long userId, Long paperId, ExamApiDtos.PaperRequest request) {
        ExamPaper paper = requirePaper(userId, paperId);
        paper.setName(request.name().strip());
        paper.setTag(requireTag(request.tag()).name());
        paper.setConceptNodeId(resolveConceptNodeId(request.conceptNodeId(), paper.getConceptNodeId()));
        paper.setDurationMinutes(request.durationMinutes());
        paperRepository.save(paper);
        int questionCount = (int) linkRepository.countByExamPaperIdAndDeleted(paperId, 0);
        List<ExamAttempt> attempts = attemptRepository
                .findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(paperId, userId, 0).stream()
                .filter(attempt -> ExamAttempt.STATUS_SUBMITTED.equals(attempt.getStatus()))
                .toList();
        return toSummary(paper, conceptName(paper.getConceptNodeId()),
                questionCount, attempts.size(), bestScore(attempts));
    }

    /** Soft-deletes the paper and its membership rows; bank questions stay for other papers. */
    @Transactional
    public void delete(Long userId, Long paperId) {
        ExamPaper paper = requirePaper(userId, paperId);
        softDeletePapers(List.of(paper));
    }

    /**
     * Soft-deletes several owned papers and their membership rows in one transaction.
     * Unknown or already-deleted ids are ignored; the return value is the number deleted.
     */
    @Transactional
    public int deleteBatch(Long userId, List<Long> paperIds) {
        List<Long> ids = paperIds == null ? List.of() : paperIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            throw ApiException.badRequest("EXAM_IDS_REQUIRED", "请选择要删除的试卷");
        }
        List<ExamPaper> papers = paperRepository.findByUserIdAndIdInAndDeleted(userId, ids, 0);
        if (papers.isEmpty()) {
            return 0;
        }
        softDeletePapers(papers);
        return papers.size();
    }

    private void softDeletePapers(List<ExamPaper> papers) {
        List<Long> ids = papers.stream().map(ExamPaper::getId).toList();
        List<ExamPaperQuestion> links = linkRepository.findByExamPaperIdInAndDeleted(ids, 0);
        for (ExamPaperQuestion link : links) {
            link.setDeleted(1);
        }
        linkRepository.saveAll(links);
        for (ExamPaper paper : papers) {
            paper.setDeleted(1);
        }
        paperRepository.saveAll(papers);
    }

    @Transactional(readOnly = true)
    public ExamApiDtos.PaperDetail detail(Long userId, Long paperId) {
        ExamPaper paper = requirePaper(userId, paperId);
        List<ExamPaperQuestion> links =
                linkRepository.findByExamPaperIdAndDeletedOrderBySortOrderAsc(paperId, 0);
        List<ExamApiDtos.QuestionCard> cards = questionCards(links);
        List<ExamAttempt> attempts = attemptRepository
                .findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(paperId, userId, 0).stream()
                .filter(attempt -> ExamAttempt.STATUS_SUBMITTED.equals(attempt.getStatus()))
                .toList();
        List<ExamApiDtos.AttemptSummary> summaries = attempts.stream()
                .map(attempt -> new ExamApiDtos.AttemptSummary(
                        attempt.getId(),
                        attempt.getStartedAt(),
                        attempt.getSubmittedAt(),
                        attempt.getStatus(),
                        modeOf(attempt),
                        attempt.getScore(),
                        attempt.getTotalScore(),
                        attempt.getOvertime() != null && attempt.getOvertime() == 1,
                        cards.size()))
                .toList();
        return new ExamApiDtos.PaperDetail(
                paper.getId(), paper.getName(), paper.getTag(), tagLabel(paper.getTag()),
                paper.getConceptNodeId(), conceptName(paper.getConceptNodeId()),
                paper.getDurationMinutes(), paper.getTotalScore(), paper.getCreatedAt(),
                cards, summaries);
    }

    /**
     * Removes a question from the paper and retires the bank row: exam-imported
     * questions are paper-scoped, so an orphan in the bank would only ever show
     * up as noise. Attempts keep their own {@code question_key} copy, so past
     * results stay explainable.
     */
    @Transactional
    public ExamApiDtos.PaperDetail removeQuestion(Long userId, Long paperId, Long questionId) {
        ExamPaper paper = requirePaper(userId, paperId);
        ExamPaperQuestion link = linkRepository
                .findByExamPaperIdAndQuestionIdAndDeleted(paperId, questionId, 0)
                .orElseThrow(() -> ApiException.notFound("EXAM_QUESTION_NOT_FOUND", "该题不在这份试卷中"));
        snapshotService.freezeExistingAttempts(paperId);
        link.setDeleted(1);
        linkRepository.save(link);
        questionRepository.findById(questionId).ifPresent(question -> {
            if (Question.DOMAIN_EXAM.equals(question.getDomain())) {
                question.setDeleted(1);
                questionRepository.save(question);
            }
        });
        recomputeTotal(paper, linkRepository.findByExamPaperIdAndDeleted(paperId, 0));
        return detail(userId, paperId);
    }

    /**
     * Opens a sitting. Practice reuses the learner's unfinished practice attempt
     * together with its saved answers/progress and has no deadline; exam always
     * starts fresh, drops any stale in-progress exam, and counts down to
     * {@code deadline}.
     */
    @Transactional
    public ExamApiDtos.StartResponse start(Long userId, Long paperId, String rawMode) {
        String mode = resolveMode(rawMode);
        ExamPaper paper = requirePaper(userId, paperId);
        List<ExamAttempt> attempts = attemptRepository
                .findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(paperId, userId, 0);

        if (ExamAttempt.MODE_PRACTICE.equals(mode)) {
            ExamAttempt existing = attempts.stream()
                    .filter(attempt -> ExamAttempt.MODE_PRACTICE.equals(modeOf(attempt)))
                    .filter(attempt -> ExamAttempt.STATUS_IN_PROGRESS.equals(attempt.getStatus()))
                    .findFirst()
                    .orElse(null);
            if (existing != null) {
                List<ExamQuestionSnapshot> snapshots = snapshotService.read(existing);
                if (snapshots.isEmpty()) {
                    snapshots = snapshotService.snapshotsForLinks(liveLinks(paperId));
                    if (!snapshots.isEmpty()) {
                        existing.setQuestionSnapshotJson(snapshotService.serialize(snapshots));
                        existing.setTotalScore(totalOf(snapshots));
                        attemptRepository.save(existing);
                    }
                }
                if (!snapshots.isEmpty()) {
                    return startResponse(existing, paper, snapshots, readProgress(existing), true);
                }
            }
            List<ExamQuestionSnapshot> snapshots = snapshotsForNewSitting(paperId);
            return createAttempt(userId, paper, mode, snapshots, List.of(), 0);
        }

        // 考试中途返回不留快照：新开一场考试前先清理同一试卷遗留的进行中考试。
        for (ExamAttempt stale : attempts) {
            if (ExamAttempt.MODE_EXAM.equals(modeOf(stale))
                    && ExamAttempt.STATUS_IN_PROGRESS.equals(stale.getStatus())) {
                softDeleteAttempt(stale);
            }
        }
        List<ExamQuestionSnapshot> snapshots = snapshotsForNewSitting(paperId);
        return createAttempt(userId, paper, mode, snapshots, List.of(), 0);
    }

    /** Saves practice answers plus the current question index so the next visit resumes in place. */
    @Transactional
    public void saveProgress(Long userId, Long attemptId, ExamApiDtos.SaveProgressRequest request) {
        ExamAttempt attempt = attemptRepository.findByIdAndUserIdAndDeleted(attemptId, userId, 0)
                .orElseThrow(() -> ApiException.notFound("EXAM_ATTEMPT_NOT_FOUND", "作答记录不存在"));
        if (!ExamAttempt.MODE_PRACTICE.equals(modeOf(attempt))) {
            throw ApiException.badRequest("EXAM_NOT_PRACTICE", "只有练习模式可以保存进度");
        }
        if (!ExamAttempt.STATUS_IN_PROGRESS.equals(attempt.getStatus())) {
            throw ApiException.conflict("EXAM_ALREADY_SUBMITTED", "这份练习已经提交，不能再保存进度");
        }
        List<ExamQuestionSnapshot> snapshots = snapshotService.read(attempt);
        Set<Long> validIds = snapshots.stream()
                .map(ExamQuestionSnapshot::questionId)
                .collect(Collectors.toSet());
        List<ExamApiDtos.AnswerItem> raw = request.answers() == null
                ? List.of() : request.answers();
        List<ExamApiDtos.AnswerItem> cleaned = raw.stream()
                .filter(item -> item != null && item.questionId() != null)
                .filter(item -> validIds.isEmpty() || validIds.contains(item.questionId()))
                .map(ExamPaperService::normalizeAnswer)
                .toList();
        int maxIndex = Math.max(0, snapshots.size() - 1);
        int lastIndex = request.lastQuestionIndex() == null ? 0
                : Math.max(0, Math.min(request.lastQuestionIndex(), maxIndex));
        try {
            attempt.setProgressJson(objectMapper.writeValueAsString(
                    new StoredProgress(cleaned, lastIndex)));
        } catch (Exception ex) {
            throw ApiException.badRequest("EXAM_PROGRESS_SAVE_FAILED", "保存练习进度失败，请重试");
        }
        attemptRepository.save(attempt);
    }

    /** Discards one unsubmitted exam sitting without retaining its snapshot. */
    @Transactional
    public void abandon(Long userId, Long attemptId) {
        attemptRepository.findByIdAndUserIdAndDeleted(attemptId, userId, 0)
                .ifPresent(attempt -> {
                    if (!ExamAttempt.MODE_EXAM.equals(modeOf(attempt))) {
                        return;
                    }
                    if (!ExamAttempt.STATUS_IN_PROGRESS.equals(attempt.getStatus())) {
                        return;
                    }
                    softDeleteAttempt(attempt);
                });
    }

    private ExamApiDtos.StartResponse createAttempt(Long userId, ExamPaper paper, String mode,
                                                    List<ExamQuestionSnapshot> snapshots,
                                                    List<ExamApiDtos.AnswerItem> savedAnswers,
                                                    int lastQuestionIndex) {
        Instant startedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        ExamAttempt attempt = new ExamAttempt();
        attempt.setUserId(userId);
        attempt.setExamPaperId(paper.getId());
        attempt.setMode(mode);
        attempt.setStatus(ExamAttempt.STATUS_IN_PROGRESS);
        attempt.setStartedAt(startedAt);
        attempt.setTotalScore(paper.getTotalScore());
        attempt.setQuestionSnapshotJson(snapshotService.serialize(snapshots));
        attemptRepository.save(attempt);
        return startResponse(attempt, paper, snapshots,
                new StoredProgress(savedAnswers, lastQuestionIndex), false);
    }

    private ExamApiDtos.StartResponse startResponse(ExamAttempt attempt, ExamPaper paper,
                                                    List<ExamQuestionSnapshot> snapshots,
                                                    StoredProgress progress, boolean resumed) {
        return new ExamApiDtos.StartResponse(
                attempt.getId(), paper.getId(), paper.getName(), tagLabel(paper.getTag()),
                modeOf(attempt), paper.getDurationMinutes(), attempt.getTotalScore(),
                attempt.getStartedAt(), deadlineFor(attempt, paper), resumed,
                progress.answers(), progress.lastQuestionIndex(), questionViews(snapshots));
    }

    private List<ExamQuestionSnapshot> snapshotsForNewSitting(Long paperId) {
        List<ExamPaperQuestion> links = liveLinks(paperId);
        if (links.isEmpty()) {
            throw ApiException.badRequest("EXAM_EMPTY", "试卷还没有题目，请先导入或新增题目");
        }
        List<ExamQuestionSnapshot> snapshots = snapshotService.snapshotsForLinks(links);
        if (snapshots.isEmpty()) {
            throw ApiException.badRequest("EXAM_EMPTY", "试卷还没有可用题目");
        }
        return snapshots;
    }

    private List<ExamPaperQuestion> liveLinks(Long paperId) {
        return linkRepository.findByExamPaperIdAndDeletedOrderBySortOrderAsc(paperId, 0);
    }

    private List<ExamApiDtos.ExamQuestionView> questionViews(List<ExamQuestionSnapshot> snapshots) {
        return snapshots.stream()
                .map(snapshot -> {
                    List<String> bank = snapshot.wordBank() == null ? List.of() : snapshot.wordBank();
                    List<ExamApiDtos.SubQuestionView> subs =
                            snapshot.subQuestions() == null ? List.of()
                                    : snapshot.subQuestions().stream()
                                            .map(sub -> new ExamApiDtos.SubQuestionView(
                                                    sub.stem(),
                                                    sub.options() == null ? List.of() : sub.options(),
                                                    ExamAnswerMode.effective(snapshot.type(), sub.answerMode(),
                                                            sub.options() == null ? List.of() : sub.options(),
                                                            bank)))
                                            .toList();
                    return new ExamApiDtos.ExamQuestionView(
                            snapshot.questionId(), snapshot.type(), snapshot.prompt(),
                            snapshot.options() == null ? List.of() : snapshot.options(),
                            snapshot.maxScore(), snapshot.material(), subs, bank);
                })
                .toList();
    }

    private StoredProgress readProgress(ExamAttempt attempt) {
        String json = attempt.getProgressJson();
        if (json == null || json.isBlank()) {
            return new StoredProgress(List.of(), 0);
        }
        try {
            StoredProgress stored = objectMapper.readValue(json, StoredProgress.class);
            if (stored == null) {
                return new StoredProgress(List.of(), 0);
            }
            List<ExamApiDtos.AnswerItem> answers = stored.answers() == null ? List.of()
                    : stored.answers().stream()
                            .filter(item -> item != null && item.questionId() != null)
                            .map(ExamPaperService::normalizeAnswer)
                            .toList();
            return new StoredProgress(answers, Math.max(0, stored.lastQuestionIndex()));
        } catch (Exception ex) {
            return new StoredProgress(List.of(), 0);
        }
    }

    private void softDeleteAttempt(ExamAttempt attempt) {
        attempt.setDeleted(1);
        attempt.setQuestionSnapshotJson(null);
        attempt.setProgressJson(null);
        attemptRepository.save(attempt);
    }

    private static Instant deadlineFor(ExamAttempt attempt, ExamPaper paper) {
        if (!ExamAttempt.MODE_EXAM.equals(modeOf(attempt))) {
            return null;
        }
        return attempt.getStartedAt().plusSeconds(paper.getDurationMinutes() * 60L);
    }

    private static BigDecimal totalOf(List<ExamQuestionSnapshot> snapshots) {
        return snapshots.stream()
                .map(snapshot -> snapshot.maxScore() == null ? BigDecimal.ZERO : snapshot.maxScore())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String resolveMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return ExamAttempt.MODE_EXAM;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case ExamAttempt.MODE_PRACTICE -> ExamAttempt.MODE_PRACTICE;
            case ExamAttempt.MODE_EXAM -> ExamAttempt.MODE_EXAM;
            default -> throw ApiException.badRequest(
                    "EXAM_MODE_INVALID", "做题模式无效，仅支持练习或考试");
        };
    }

    private static String modeOf(ExamAttempt attempt) {
        return ExamAttempt.MODE_PRACTICE.equals(attempt.getMode())
                ? ExamAttempt.MODE_PRACTICE : ExamAttempt.MODE_EXAM;
    }

    /** Skipped rows carry no answer payload; keep the marker but clear any text. */
    private static ExamApiDtos.AnswerItem normalizeAnswer(ExamApiDtos.AnswerItem item) {
        boolean skipped = item.skipped();
        return new ExamApiDtos.AnswerItem(
                item.questionId(),
                skipped ? "" : (item.answer() == null ? "" : item.answer()),
                skipped);
    }

    private record StoredProgress(List<ExamApiDtos.AnswerItem> answers, int lastQuestionIndex) {
    }

    public ExamPaper requirePaper(Long userId, Long paperId) {
        return paperRepository.findByIdAndUserIdAndDeleted(paperId, userId, 0)
                .orElseThrow(() -> ApiException.notFound("EXAM_NOT_FOUND", "试卷不存在"));
    }

    List<ExamApiDtos.QuestionCard> questionCards(List<ExamPaperQuestion> links) {
        Map<Long, Question> questions = questionsByIds(links);
        List<ExamApiDtos.QuestionCard> cards = new ArrayList<>();
        for (ExamPaperQuestion link : links) {
            Question question = questions.get(link.getQuestionId());
            if (question == null || question.getDeleted() == 1) {
                continue;
            }
            cards.add(new ExamApiDtos.QuestionCard(
                    question.getId(), question.getQuestionKey(), question.getType(),
                    question.getPrompt(), readOptions(question.getOptionsJson()),
                    link.getScore(), link.getSortOrder(),
                    question.getMaterial(),
                    subViews(question.getType(), readOptions(question.getWordBankJson()),
                            question.getSubQuestionsJson()),
                    readOptions(question.getWordBankJson())));
        }
        return cards;
    }

    void recomputeTotal(ExamPaper paper, List<ExamPaperQuestion> liveLinks) {
        BigDecimal total = liveLinks.stream()
                .map(ExamPaperQuestion::getScore)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        paper.setTotalScore(total);
        paperRepository.save(paper);
    }

    private Map<Long, Question> questionsByIds(List<ExamPaperQuestion> links) {
        if (links.isEmpty()) {
            return Map.of();
        }
        return questionRepository.findAllById(links.stream().map(ExamPaperQuestion::getQuestionId).toList())
                .stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
    }

    private List<String> readOptions(String optionsJson) {
        if (optionsJson == null || optionsJson.isBlank()) {
            return List.of();
        }
        try {
            List<String> options = objectMapper.readValue(optionsJson, new TypeReference<List<String>>() {
            });
            return options == null ? List.of() : options;
        } catch (Exception ex) {
            return List.of();
        }
    }

    /** Stored sub-questions with answers stripped — display views must never leak them. */
    private List<ExamApiDtos.SubQuestionView> subViews(
            String type, List<String> wordBank, String subQuestionsJson) {
        return readStoredSubQuestions(subQuestionsJson).stream()
                .map(sub -> new ExamApiDtos.SubQuestionView(sub.stem(),
                        sub.options() == null ? List.of() : sub.options(),
                        ExamAnswerMode.effective(type, sub.answerMode(),
                                sub.options() == null ? List.of() : sub.options(), wordBank)))
                .toList();
    }

    List<ExamApiDtos.SubQuestion> readStoredSubQuestions(String subQuestionsJson) {
        if (subQuestionsJson == null || subQuestionsJson.isBlank()) {
            return List.of();
        }
        try {
            List<ExamApiDtos.SubQuestion> subs = objectMapper.readValue(subQuestionsJson,
                    new TypeReference<List<ExamApiDtos.SubQuestion>>() {
                    });
            return subs == null ? List.of() : subs;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private ExamTag requireTag(String value) {
        ExamTag tag = ExamTag.from(value);
        if (tag == null) {
            throw ApiException.badRequest("EXAM_TAG_INVALID", "试卷标签不在可选范围内");
        }
        return tag;
    }

    /**
     * Associates a paper with a KNOWLEDGE node. Re-submitting the paper's
     * existing id is allowed even if that node has since been deleted, so
     * editing unrelated fields never fails on a stale association.
     */
    private Long resolveConceptNodeId(Long requestedId, Long currentId) {
        if (requestedId == null) {
            return null;
        }
        if (requestedId.equals(currentId)) {
            return requestedId;
        }
        ConceptNode node = conceptNodeRepository.findById(requestedId)
                .orElseThrow(() -> ApiException.badRequest(
                        "EXAM_CONCEPT_NOT_FOUND", "关联的概念知识点不存在"));
        if (node.getNodeType() != ConceptNodeType.KNOWLEDGE) {
            throw ApiException.badRequest(
                    "EXAM_CONCEPT_NOT_KNOWLEDGE", "只能关联概念知识节点");
        }
        return node.getId();
    }

    private String conceptName(Long conceptNodeId) {
        if (conceptNodeId == null) {
            return null;
        }
        return conceptNodeRepository.findById(conceptNodeId)
                .map(ConceptNode::getName)
                .orElse(null);
    }

    private Map<Long, String> conceptNames(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return conceptNodeRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(ConceptNode::getId, ConceptNode::getName));
    }

    private ExamApiDtos.PaperSummary toSummary(ExamPaper paper, String conceptName,
                                               int questionCount, int attemptCount,
                                               BigDecimal bestScore) {
        return new ExamApiDtos.PaperSummary(
                paper.getId(), paper.getName(), paper.getTag(), tagLabel(paper.getTag()),
                paper.getConceptNodeId(), conceptName,
                paper.getDurationMinutes(), paper.getTotalScore(), questionCount,
                paper.getUpdatedAt(), attemptCount, bestScore);
    }

    private BigDecimal bestScore(List<ExamAttempt> attempts) {
        return attempts.stream()
                .filter(attempt -> ExamAttempt.STATUS_SUBMITTED.equals(attempt.getStatus()))
                .map(ExamAttempt::getScore)
                .filter(java.util.Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
    }

    static String tagLabel(String tag) {
        ExamTag parsed = ExamTag.from(tag);
        return parsed == null ? tag : parsed.getLabel();
    }
}
