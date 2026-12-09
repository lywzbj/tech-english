package com.techenglish.concept.exercise;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ConceptExerciseSetRepository extends JpaRepository<ConceptExerciseSet, Long> {

    List<ConceptExerciseSet> findByUserIdAndConceptNodeIdOrderByCreatedAtDesc(Long userId, Long conceptNodeId);

    Optional<ConceptExerciseSet> findByIdAndUserId(Long id, Long userId);

    /** Prompt de-duplication for the next generation. */
    List<ConceptExerciseSet> findTop2ByUserIdAndConceptNodeIdOrderByCreatedAtDesc(Long userId,
                                                                                Long conceptNodeId);
}
