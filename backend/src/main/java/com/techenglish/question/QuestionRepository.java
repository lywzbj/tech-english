package com.techenglish.question;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface QuestionRepository extends JpaRepository<Question, Long> {

    /** Grammar pools for one topic; insertion order keeps seed questions ahead of AI rows. */
    List<Question> findByDomainAndTopicIdAndDeletedOrderByIdAsc(String domain, Long topicId, Integer deleted);

    /** Static reading questions of one article, in display order. */
    List<Question> findByDomainAndArticleIdAndDeletedOrderBySortOrderAsc(String domain, Long articleId,
                                                                         Integer deleted);

    /** One self-test paper: the AI rows generated for a quiz set. */
    List<Question> findByDomainAndQuizSetIdOrderBySortOrderAsc(String domain, Long quizSetId);

    /** One concept practice set, in display order. */
    List<Question> findByConceptSetIdAndDeletedOrderBySortOrderAsc(Long conceptSetId, Integer deleted);

    /**
     * Static reading-comprehension questions for every article (AI self-test rows have
     * quiz_set_id set and are excluded). No entity-level restriction exists on Question,
     * so soft-deleted rows ride along for sync tombstones.
     */
    @Query("SELECT q FROM Question q WHERE q.domain = :domain AND q.articleId IS NOT NULL "
            + "AND q.quizSetId IS NULL ORDER BY q.articleId ASC, q.sortOrder ASC, q.id ASC")
    List<Question> findStaticReading(@Param("domain") String domain);

    /** Recent concept practice prompts used to avoid repeating the same items. */
    List<Question> findByConceptSetIdInAndDeletedOrderBySortOrderAsc(Collection<Long> conceptSetIds,
                                                                     Integer deleted);
}
