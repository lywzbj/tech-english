package com.techenglish.reading;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ReadingNoteRepository extends JpaRepository<ReadingNote, Long> {

    List<ReadingNote> findByUserIdAndArticleIdAndDeletedOrderByIdAsc(Long userId, Long articleId, Integer deleted);

    /** Sync snapshot for one learner: includes soft-deleted rows so tombstones reach the app. */
    List<ReadingNote> findByUserIdOrderByIdAsc(Long userId);

    Optional<ReadingNote> findByUserIdAndArticleIdAndNoteTypeAndTextHashAndDeleted(
            Long userId, Long articleId, String noteType, String textHash, Integer deleted);

    /**
     * The entity-level {@code @SQLRestriction} hides soft-deleted rows from derived
     * queries, but the unique key still covers them. Re-saving the same text after a
     * delete must revive the old row rather than insert a duplicate.
     */
    @Query(value = "SELECT * FROM reading_note WHERE user_id = :userId AND article_id = :articleId "
            + "AND note_type = :noteType AND text_hash = :textHash LIMIT 1", nativeQuery = true)
    Optional<ReadingNote> findAnyIncludingDeleted(@Param("userId") Long userId,
                                                  @Param("articleId") Long articleId,
                                                  @Param("noteType") String noteType,
                                                  @Param("textHash") String textHash);
}
