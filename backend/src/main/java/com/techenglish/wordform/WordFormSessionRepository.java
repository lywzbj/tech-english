package com.techenglish.wordform;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface WordFormSessionRepository extends JpaRepository<WordFormSession, Long> {

    Optional<WordFormSession> findByIdAndUserId(Long id, Long userId);

    Optional<WordFormSession> findFirstByUserIdAndFinishedAtIsNullOrderByCreatedAtDesc(Long userId);

    List<WordFormSession> findTop6ByUserIdAndFinishedAtIsNotNullOrderByFinishedAtDesc(Long userId);

    List<WordFormSession> findByUserIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
            Long userId, Instant from);
}
