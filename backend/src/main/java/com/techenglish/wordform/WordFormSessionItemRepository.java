package com.techenglish.wordform;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WordFormSessionItemRepository extends JpaRepository<WordFormSessionItem, Long> {

    List<WordFormSessionItem> findBySessionIdOrderByPositionAsc(Long sessionId);

    Optional<WordFormSessionItem> findBySessionIdAndItemId(Long sessionId, Long itemId);
}
