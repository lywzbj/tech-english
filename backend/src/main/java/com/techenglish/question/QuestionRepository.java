package com.techenglish.question;

import org.springframework.data.jpa.repository.JpaRepository;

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

    /** Recent concept practice prompts used to avoid repeating the same items. */
    List<Question> findByConceptSetIdInAndDeletedOrderBySortOrderAsc(Collection<Long> conceptSetIds,
                                                                     Integer deleted);
}
