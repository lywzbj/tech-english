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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
        if (papers.isEmpty()) {
            return List.of();
        }
        List<Long> paperIds = papers.stream().map(ExamPaper::getId).toList();
        Map<Long, Long> questionCounts = linkRepository.findByExamPaperIdInAndDeleted(paperIds, 0).stream()
                .collect(Collectors.groupingBy(ExamPaperQuestion::getExamPaperId, Collectors.counting()));
        Map<Long, List<ExamAttempt>> history = attemptRepository
                .findByUserIdAndDeletedOrderByIdDesc(userId, 0).stream()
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
                .findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(paperId, userId, 0);
        return toSummary(paper, conceptName(paper.getConceptNodeId()),
                questionCount, attempts.size(), bestScore(attempts));
    }

    /** Soft-deletes the paper and its membership rows; bank questions stay for other papers. */
    @Transactional
    public void delete(Long userId, Long paperId) {
        ExamPaper paper = requirePaper(userId, paperId);
        List<ExamPaperQuestion> links = linkRepository.findByExamPaperIdAndDeleted(paperId, 0);
        for (ExamPaperQuestion link : links) {
            link.setDeleted(1);
        }
        linkRepository.saveAll(links);
        paper.setDeleted(1);
        paperRepository.save(paper);
    }

    @Transactional(readOnly = true)
    public ExamApiDtos.PaperDetail detail(Long userId, Long paperId) {
        ExamPaper paper = requirePaper(userId, paperId);
        List<ExamPaperQuestion> links =
                linkRepository.findByExamPaperIdAndDeletedOrderBySortOrderAsc(paperId, 0);
        List<ExamApiDtos.QuestionCard> cards = questionCards(links);
        List<ExamAttempt> attempts = attemptRepository
                .findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(paperId, userId, 0);
        List<ExamApiDtos.AttemptSummary> summaries = attempts.stream()
                .map(attempt -> new ExamApiDtos.AttemptSummary(
                        attempt.getId(),
                        attempt.getStartedAt(),
                        attempt.getSubmittedAt(),
                        attempt.getStatus(),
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

    /** Opens a new sitting; the client counts down from {@code deadline}. */
    @Transactional
    public ExamApiDtos.StartResponse start(Long userId, Long paperId) {
        ExamPaper paper = requirePaper(userId, paperId);
        List<ExamPaperQuestion> links =
                linkRepository.findByExamPaperIdAndDeletedOrderBySortOrderAsc(paperId, 0);
        if (links.isEmpty()) {
            throw ApiException.badRequest("EXAM_EMPTY", "试卷还没有题目，请先导入或新增题目");
        }
        List<ExamQuestionSnapshot> snapshots = snapshotService.snapshotsForLinks(links);
        if (snapshots.isEmpty()) {
            throw ApiException.badRequest("EXAM_EMPTY", "试卷还没有可用题目");
        }
        Instant startedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        ExamAttempt attempt = new ExamAttempt();
        attempt.setUserId(userId);
        attempt.setExamPaperId(paperId);
        attempt.setStatus(ExamAttempt.STATUS_IN_PROGRESS);
        attempt.setStartedAt(startedAt);
        attempt.setTotalScore(paper.getTotalScore());
        attempt.setQuestionSnapshotJson(snapshotService.serialize(snapshots));
        attemptRepository.save(attempt);

        List<ExamApiDtos.ExamQuestionView> views = snapshots.stream()
                .map(snapshot -> new ExamApiDtos.ExamQuestionView(
                        snapshot.questionId(), snapshot.type(), snapshot.prompt(),
                        snapshot.options() == null ? List.of() : snapshot.options(),
                        snapshot.maxScore(), snapshot.material(),
                        snapshot.subQuestions() == null ? List.of()
                                : snapshot.subQuestions().stream()
                                        .map(sub -> new ExamApiDtos.SubQuestionView(
                                                sub.stem(), sub.options() == null ? List.of() : sub.options()))
                                        .toList()))
                .toList();
        return new ExamApiDtos.StartResponse(
                attempt.getId(), paper.getId(), paper.getName(), tagLabel(paper.getTag()),
                paper.getDurationMinutes(), paper.getTotalScore(), startedAt,
                startedAt.plusSeconds(paper.getDurationMinutes() * 60L), views);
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
                    question.getMaterial(), subViews(question.getSubQuestionsJson())));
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
    private List<ExamApiDtos.SubQuestionView> subViews(String subQuestionsJson) {
        return readStoredSubQuestions(subQuestionsJson).stream()
                .map(sub -> new ExamApiDtos.SubQuestionView(sub.stem(),
                        sub.options() == null ? List.of() : sub.options()))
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
