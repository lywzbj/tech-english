package com.techenglish.review;

import com.techenglish.common.ApiException;
import com.techenglish.concept.ConceptNode;
import com.techenglish.concept.ConceptNodeRepository;
import com.techenglish.concept.ConceptNodeType;
import com.techenglish.plan.PlanService;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionAttemptRepository;
import com.techenglish.vocabulary.VocabularyDtos;
import com.techenglish.vocabulary.VocabularyService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 「今日学习」回顾推送。
 *
 * <p>概念知识按艾宾浩斯间隔（1 / 2 / 4 / 7 / 15 / 30 / 60 / 120 天）安排回顾：
 * 打开讲义会记录一次学习，只有到了下次回顾日才推进阶段；同一天重复打开不重复推进。
 * 当天推送三类知识点：昨天学过的、按曲线到期（即将遗忘）的、概念习题里曾答错的。
 */
@Service
@RequiredArgsConstructor
public class DailyReviewService {

    public static final String REASON_YESTERDAY = "YESTERDAY";
    public static final String REASON_EBBINGHAUS = "EBBINGHAUS";
    public static final String REASON_WRONG = "WRONG";

    /** 每日粒度下的艾宾浩斯间隔（天）；索引即复习阶段。 */
    static final int[] EBBINGHAUS_INTERVALS = {1, 2, 4, 7, 15, 30, 60, 120};
    private static final int MAX_CONCEPT_ITEMS = 12;
    private static final int MAX_WRONG_SUBPOINTS = 4;
    private static final int VOCAB_PREVIEW_LIMIT = 6;

    private final ConceptNodeRepository nodeRepository;
    private final ConceptStudyStateRepository stateRepository;
    private final QuestionAttemptRepository attemptRepository;
    private final VocabularyService vocabularyService;

    /** 前端打开讲义时调用；同一用户同一知识点同一天只记录一次。 */
    @Transactional
    public ReviewDtos.StudyRecordResponse recordStudy(Long userId, Long nodeId) {
        ConceptNode node = nodeRepository.findById(nodeId)
                .orElseThrow(() -> ApiException.notFound("CONCEPT_NODE_NOT_FOUND", "概念节点不存在"));
        if (node.getNodeType() != ConceptNodeType.KNOWLEDGE) {
            throw ApiException.badRequest("CONCEPT_NOT_KNOWLEDGE", "只能记录知识点讲义的学习");
        }

        LocalDate today = LocalDate.now(PlanService.APP_ZONE);
        ConceptStudyState state =
                stateRepository.findByUserIdAndConceptNodeId(userId, nodeId).orElse(null);
        boolean advanced = false;
        if (state == null) {
            state = new ConceptStudyState();
            state.setUserId(userId);
            state.setConceptNodeId(nodeId);
            state.setFirstStudiedOn(today);
            state.setLastStudiedOn(today);
            state.setReviewStage(0);
            state.setNextReviewOn(today.plusDays(intervalFor(0)));
            state.setReviewCount(0);
            advanced = true;
            state = stateRepository.save(state);
        } else if (!today.equals(state.getLastStudiedOn())) {
            boolean due = !today.isBefore(state.getNextReviewOn());
            if (due) {
                int nextStage = Math.min(state.getReviewStage() + 1,
                        EBBINGHAUS_INTERVALS.length - 1);
                state.setReviewStage(nextStage);
                state.setNextReviewOn(today.plusDays(intervalFor(nextStage)));
                state.setReviewCount(state.getReviewCount() + 1);
                advanced = true;
            }
            // 提前重读也记作“昨天学过”，但不提前推进复习阶段。
            state.setLastStudiedOn(today);
            state = stateRepository.save(state);
        }
        return new ReviewDtos.StudyRecordResponse(
                nodeId,
                state.getLastStudiedOn(),
                state.getNextReviewOn(),
                state.getReviewStage(),
                state.getReviewCount(),
                advanced);
    }

    /** 汇总当天要推送给用户的回顾内容（概念知识点 + 生词队列）。 */
    @Transactional(readOnly = true)
    public ReviewDtos.DailyReviewResponse daily(Long userId) {
        LocalDate today = LocalDate.now(PlanService.APP_ZONE);
        LocalDate yesterday = today.minusDays(1);

        Map<Long, Candidate> candidates = new LinkedHashMap<>();
        for (ConceptStudyState state : stateRepository.findByUserId(userId)) {
            boolean learnedYesterday = yesterday.equals(state.getLastStudiedOn());
            boolean due = !state.getNextReviewOn().isAfter(today);
            if (!learnedYesterday && !due) {
                continue;
            }
            Candidate candidate = candidates.computeIfAbsent(state.getConceptNodeId(),
                    Candidate::new);
            candidate.state = state;
            if (learnedYesterday) {
                candidate.reasons.add(REASON_YESTERDAY);
            }
            if (due) {
                candidate.reasons.add(REASON_EBBINGHAUS);
            }
        }

        Map<Long, WrongSummary> wrongByNode = wrongSummaries(userId);
        for (Map.Entry<Long, WrongSummary> entry : wrongByNode.entrySet()) {
            Candidate candidate = candidates.computeIfAbsent(entry.getKey(), Candidate::new);
            candidate.wrong = entry.getValue();
            candidate.reasons.add(REASON_WRONG);
        }

        Map<Long, ConceptNode> nodes = candidates.isEmpty()
                ? Map.of()
                : nodeRepository.findAllById(candidates.keySet()).stream()
                .filter(node -> node.getNodeType() == ConceptNodeType.KNOWLEDGE)
                .collect(Collectors.toMap(ConceptNode::getId, Function.identity()));

        List<ReviewDtos.ConceptReviewItem> items = candidates.values().stream()
                .filter(candidate -> nodes.containsKey(candidate.nodeId))
                .map(candidate -> toItem(candidate, nodes.get(candidate.nodeId)))
                .sorted(Comparator
                        .comparingInt(DailyReviewService::reasonRank)
                        .thenComparing(item -> item.nextReviewOn() == null
                                ? LocalDate.MAX : item.nextReviewOn())
                        .thenComparing(Comparator.comparingInt(
                                ReviewDtos.ConceptReviewItem::wrongCount).reversed())
                        .thenComparingLong(ReviewDtos.ConceptReviewItem::nodeId))
                .toList();

        List<ReviewDtos.ConceptReviewItem> preview = items.stream()
                .limit(MAX_CONCEPT_ITEMS)
                .toList();
        long reviewedToday = stateRepository.countByUserIdAndLastStudiedOn(userId, today);
        VocabularyDtos.ReviewQueueResponse vocab =
                vocabularyService.reviewQueue(userId, VOCAB_PREVIEW_LIMIT);
        return new ReviewDtos.DailyReviewResponse(
                today, preview, items.size(), reviewedToday, vocab);
    }

    private Map<Long, WrongSummary> wrongSummaries(Long userId) {
        Map<Long, WrongSummary> result = new HashMap<>();
        List<Object[]> rows = attemptRepository.conceptWrongByNode(userId, Question.DOMAIN_CONCEPT);
        if (rows == null) {
            return result;
        }
        for (Object[] row : rows) {
            if (row == null || row[0] == null) {
                continue;
            }
            long nodeId = ((Number) row[0]).longValue();
            String subPoint = row[1] == null ? null : row[1].toString();
            int wrongCount = row[2] == null ? 0 : ((Number) row[2]).intValue();
            if (wrongCount <= 0) {
                continue;
            }
            WrongSummary summary = result.computeIfAbsent(nodeId, key -> new WrongSummary());
            summary.total += wrongCount;
            if (subPoint != null && !subPoint.isBlank()) {
                summary.subPointCounts.merge(subPoint.strip(), wrongCount, Integer::sum);
            }
        }
        return result;
    }

    private ReviewDtos.ConceptReviewItem toItem(Candidate candidate, ConceptNode node) {
        ConceptStudyState state = candidate.state;
        WrongSummary wrong = candidate.wrong;
        return new ReviewDtos.ConceptReviewItem(
                candidate.nodeId,
                node.getName(),
                node.getSummary(),
                List.copyOf(candidate.reasons),
                state == null ? null : state.getLastStudiedOn(),
                state == null ? null : state.getNextReviewOn(),
                state == null ? 0 : state.getReviewStage(),
                wrong == null ? 0 : wrong.total,
                wrong == null ? List.of() : wrong.topSubPoints());
    }

    private static int reasonRank(ReviewDtos.ConceptReviewItem item) {
        if (item.reasons().contains(REASON_YESTERDAY)) {
            return 0;
        }
        if (item.reasons().contains(REASON_EBBINGHAUS)) {
            return 1;
        }
        return 2;
    }

    private static int intervalFor(int stage) {
        int index = Math.max(0, Math.min(stage, EBBINGHAUS_INTERVALS.length - 1));
        return EBBINGHAUS_INTERVALS[index];
    }

    private static final class Candidate {
        private final long nodeId;
        private final List<String> reasons = new ArrayList<>();
        private ConceptStudyState state;
        private WrongSummary wrong;

        private Candidate(Long nodeId) {
            this.nodeId = nodeId;
        }
    }

    private static final class WrongSummary {
        private int total;
        private final Map<String, Integer> subPointCounts = new HashMap<>();

        private List<String> topSubPoints() {
            if (subPointCounts.isEmpty()) {
                return List.of();
            }
            Set<String> keys = subPointCounts.keySet();
            return keys.stream()
                    .filter(Objects::nonNull)
                    .sorted(Comparator
                            .comparing((String label) -> subPointCounts.getOrDefault(label, 0))
                            .reversed()
                            .thenComparing(Comparator.naturalOrder()))
                    .limit(MAX_WRONG_SUBPOINTS)
                    .toList();
        }
    }
}
