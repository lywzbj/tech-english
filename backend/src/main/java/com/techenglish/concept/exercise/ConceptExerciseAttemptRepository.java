package com.techenglish.concept.exercise;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ConceptExerciseAttemptRepository extends JpaRepository<ConceptExerciseAttempt, Long> {

    List<ConceptExerciseAttempt> findByUserIdAndSetIdOrderBySubmittedAtDescIdDesc(Long userId, Long setId);

    Optional<ConceptExerciseAttempt> findByIdAndUserIdAndSetId(Long id, Long userId, Long setId);

    /** Snapshot counts per set for the setup list, avoiding one query per set. */
    @Query("""
            select a.setId, count(a.id) from ConceptExerciseAttempt a
            where a.userId = :userId and a.setId in :setIds
            group by a.setId
            """)
    List<Object[]> countBySetIds(@Param("userId") Long userId, @Param("setIds") List<Long> setIds);
}
