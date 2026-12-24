package com.techenglish.concept.exercise;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ConceptExerciseNoteRepository extends JpaRepository<ConceptExerciseNote, Long> {

    List<ConceptExerciseNote> findByUserIdAndAttemptIdAndDeletedOrderByQuestionIndexAscIdAsc(
            Long userId, Long attemptId, Integer deleted);

    Optional<ConceptExerciseNote> findByIdAndUserIdAndDeleted(Long id, Long userId, Integer deleted);

    Optional<ConceptExerciseNote> findByUserIdAndAttemptIdAndQuestionIndexAndDeleted(
            Long userId, Long attemptId, Integer questionIndex, Integer deleted);

    /**
     * The unique key still covers soft-deleted rows. Saving a note again for the
     * same question after a delete must revive the old row instead of inserting
     * a duplicate.
     */
    @Query(value = "SELECT * FROM concept_exercise_note WHERE user_id = :userId "
            + "AND attempt_id = :attemptId AND question_index = :questionIndex LIMIT 1",
            nativeQuery = true)
    Optional<ConceptExerciseNote> findAnyIncludingDeleted(@Param("userId") Long userId,
                                                         @Param("attemptId") Long attemptId,
                                                         @Param("questionIndex") Integer questionIndex);
}
