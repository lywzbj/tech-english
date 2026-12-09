package com.techenglish.wordform;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WordFormProgressRepository extends JpaRepository<WordFormProgress, Long> {

    List<WordFormProgress> findByUserId(Long userId);

    Optional<WordFormProgress> findByUserIdAndItemId(Long userId, Long itemId);
}
