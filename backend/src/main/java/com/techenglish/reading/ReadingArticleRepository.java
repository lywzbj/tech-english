package com.techenglish.reading;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ReadingArticleRepository extends JpaRepository<ReadingArticle, Long> {
    List<ReadingArticle> findAllByOrderBySourceTypeAscIdAsc();

    List<ReadingArticle> findBySourceTypeOrderByIdAsc(ReadingSourceType sourceType);

    long countByTagId(Long tagId);

    /** Seed guard only: counts soft-deleted rows too, bypassing the entity-level restriction. */
    @Query(value = "SELECT COUNT(*) FROM reading_article", nativeQuery = true)
    long countAny();
}
