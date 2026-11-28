package com.techenglish.question;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface QuestionAttemptRepository extends JpaRepository<QuestionAttempt, Long> {

    /** Projection for the best score of each persisted paper. */
    interface PaperBestScore {
        Long getPaperId();

        BigDecimal getScore();
    }

    List<QuestionAttempt> findTop30ByUserIdAndDomainAndTopicIdOrderByIdDesc(Long userId, String domain,
                                                                            Long topicId);

    /** Per-paper best score, used for staged unlocking and mastery. */
    @Query("""
            select a.paperId as paperId, max(a.paperScore) as score
            from QuestionAttempt a
            where a.userId = :userId and a.domain = :domain and a.topicId = :topicId
              and a.paperId is not null
            group by a.paperId
            """)
    List<PaperBestScore> findBestPaperScores(@Param("userId") Long userId, @Param("domain") String domain,
                                             @Param("topicId") Long topicId);

    List<QuestionAttempt> findByUserIdAndDomainAndQuestionKeyIn(Long userId, String domain,
                                                                List<String> questionKeys);
}
