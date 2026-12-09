package com.techenglish.concept.note;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ConceptNoteRepository extends JpaRepository<ConceptNote, Long> {

    List<ConceptNote> findByUserIdAndConceptNodeIdAndDeletedOrderByIdAsc(
            Long userId, Long conceptNodeId, Integer deleted);

    Optional<ConceptNote> findByIdAndUserIdAndDeleted(Long id, Long userId, Integer deleted);

    Optional<ConceptNote> findByUserIdAndConceptNodeIdAndTextHashAndDeleted(
            Long userId, Long conceptNodeId, String textHash, Integer deleted);

    /**
     * The unique key still covers soft-deleted rows. Re-saving the same passage
     * after a delete must revive the old row rather than insert a duplicate.
     */
    @Query(value = "SELECT * FROM concept_note WHERE user_id = :userId "
            + "AND concept_node_id = :conceptNodeId AND text_hash = :textHash LIMIT 1",
            nativeQuery = true)
    Optional<ConceptNote> findAnyIncludingDeleted(@Param("userId") Long userId,
                                                  @Param("conceptNodeId") Long conceptNodeId,
                                                  @Param("textHash") String textHash);
}
