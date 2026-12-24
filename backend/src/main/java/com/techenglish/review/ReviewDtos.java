package com.techenglish.review;

import com.techenglish.vocabulary.VocabularyDtos;

import java.time.LocalDate;
import java.util.List;

public final class ReviewDtos {

    private ReviewDtos() {
    }

    /** 记录一次讲义学习/回顾后的下一阶段安排。 */
    public record StudyRecordResponse(
            Long conceptNodeId,
            LocalDate lastStudiedOn,
            LocalDate nextReviewOn,
            int reviewStage,
            int reviewCount,
            /** 是否新建了状态或推进了复习阶段（同日重复打开为 false）。 */
            boolean advanced
    ) {
    }

    /**
     * 今日需要回顾的一个概念知识点。
     *
     * @param reasons YESTERDAY（昨天学过）、EBBINGHAUS（按曲线到期/即将遗忘）、WRONG（习题曾错）
     */
    public record ConceptReviewItem(
            Long nodeId,
            String name,
            String summary,
            List<String> reasons,
            LocalDate lastStudiedOn,
            LocalDate nextReviewOn,
            int reviewStage,
            int wrongCount,
            List<String> wrongSubPoints
    ) {
    }

    /** 「今日学习」页的回顾推送：概念回顾 + 生词本待复习队列。 */
    public record DailyReviewResponse(
            LocalDate date,
            List<ConceptReviewItem> concepts,
            /** 符合回顾条件的知识点总数（concepts 可能只展示前 N 个）。 */
            int conceptTotal,
            /** 今天已经打开过讲义的知识点数量。 */
            long conceptsReviewedToday,
            VocabularyDtos.ReviewQueueResponse vocab
    ) {
    }
}
