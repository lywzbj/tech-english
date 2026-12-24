package com.techenglish.review;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ConceptStudyStateRepository extends JpaRepository<ConceptStudyState, Long> {

    Optional<ConceptStudyState> findByUserIdAndConceptNodeId(Long userId, Long conceptNodeId);

    List<ConceptStudyState> findByUserId(Long userId);

    long countByUserIdAndLastStudiedOn(Long userId, LocalDate lastStudiedOn);
}
