package com.techenglish.question;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Set;

public interface QuestionAttemptRepository extends JpaRepository<QuestionAttempt, Long> {

    List<QuestionAttempt> findTop30ByUserIdAndDomainAndTopicIdOrderByIdDesc(Long userId, String domain,
                                                                            Long topicId);

    /** Keys answered correctly at least once. Monotonic (attempts are never deleted),
     *  so a pool "exhausted" on this set stays exhausted between draw and submit. */
    @Query("""
            select distinct a.questionKey from QuestionAttempt a
            where a.userId = :userId and a.domain = :domain and a.topicId = :topicId and a.correct = true
            """)
    Set<String> findCorrectQuestionKeys(@Param("userId") Long userId, @Param("domain") String domain,
                                        @Param("topicId") Long topicId);

    /** Keys answered wrongly at least once — the candidate set for wrong-answer
     *  re-practice in the boss paper. Also monotonic. */
    @Query("""
            select distinct a.questionKey from QuestionAttempt a
            where a.userId = :userId and a.domain = :domain and a.topicId = :topicId and a.correct = false
            """)
    Set<String> findWrongQuestionKeys(@Param("userId") Long userId, @Param("domain") String domain,
                                      @Param("topicId") Long topicId);

    /** Wrong-answer count for one question: the "这题错过几次" signal. */
    @Query("""
            select a.questionKey, count(a.id) from QuestionAttempt a
            where a.userId = :userId and a.domain = :domain and a.correct = false
            group by a.questionKey
            """)
    List<Object[]> wrongCountsByDomain(@Param("userId") Long userId, @Param("domain") String domain);

    List<QuestionAttempt> findByUserIdAndDomainAndQuestionKeyIn(Long userId, String domain,
                                                                List<String> questionKeys);

    /**
     * Concept sub-point stats: for every section label of the learner's own
     * concept papers, return {@code [label, attempts, wrong]}. Labels live on
     * {@code question.sub_point}; deleted question rows are ignored so a removed
     * paper cannot skew future generation.
     */
    @Query("""
            select q.subPoint, count(a.id),
                   sum(case when a.correct = false then 1 else 0 end)
            from QuestionAttempt a, Question q
            where a.questionKey = q.questionKey
              and a.userId = :userId
              and a.domain = :domain
              and q.conceptSetId in :setIds
              and q.deleted = 0
              and q.subPoint is not null
              and q.subPoint <> ''
            group by q.subPoint
            """)
    List<Object[]> conceptSubPointStats(@Param("userId") Long userId,
                                        @Param("domain") String domain,
                                        @Param("setIds") List<Long> setIds);

    /**
     * 「今日学习」回顾用：按概念知识点聚合所有答错过的题目，返回
     * {@code [conceptNodeId, subPoint, wrongCount]}。
     * 排除已删除的套卷与题目，避免旧套卷残留影响当前知识点。
     */
    @Query("""
            select s.conceptNodeId, q.subPoint, count(a.id)
            from QuestionAttempt a, Question q, ConceptExerciseSet s
            where a.questionKey = q.questionKey
              and q.conceptSetId = s.id
              and a.userId = :userId
              and a.domain = :domain
              and a.correct = false
              and q.deleted = 0
              and s.deleted = 0
            group by s.conceptNodeId, q.subPoint
            """)
    List<Object[]> conceptWrongByNode(@Param("userId") Long userId, @Param("domain") String domain);
}
