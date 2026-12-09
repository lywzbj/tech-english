package com.techenglish.concept.note;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;

/**
 * One private note the learner attached to a concept lecture. The lecture and the
 * tree are global, so the row carries {@code user_id}; notes are only ever queried
 * by the current user. A note either annotates a passage ({@code selected_text} +
 * {@code text_hash} + {@code block_index}) or the whole knowledge node (all three
 * anchor fields null).
 *
 * <p>Deleting a note soft-deletes the row. The unique key covers
 * {@code (user_id, concept_node_id, text_hash)}, so re-saving a previously deleted
 * passage revives that row instead of colliding with the unique index. Queries
 * filter {@code deleted = 0} explicitly, following {@code ReadingNote}: Hibernate's
 * {@code merge()} would otherwise fail to see the soft-deleted row on revival.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "concept_note")
@SQLDelete(sql = "UPDATE concept_note SET deleted = 1 WHERE id = ?")
public class ConceptNote extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "concept_node_id", nullable = false)
    private Long conceptNodeId;

    /** SUPPLEMENT / CORRECTION / QUESTION — see {@link ConceptNoteType}. */
    @Column(name = "note_type", nullable = false, length = 20)
    private String noteType;

    /** SHA-256 of the normalised, lower-cased selected text; null for a whole-node note. */
    @Column(name = "text_hash", length = 64)
    private String textHash;

    @Column(name = "selected_text", columnDefinition = "TEXT")
    private String selectedText;

    /** Text of the block the selection sits in; shown as context in the panel. */
    @Column(name = "context_text", columnDefinition = "TEXT")
    private String contextText;

    /** Heading slug (h-xxx) of the section the selection sits in; jump target. */
    @Column(name = "heading_id", length = 200)
    private String headingId;

    /** Heading text, used as a fallback when the slug no longer resolves. */
    @Column(name = "heading_text", length = 240)
    private String headingText;

    /** Index of the selected block in the rendered lecture; null for a whole-node note. */
    @Column(name = "block_index")
    private Integer blockIndex;

    @Column(nullable = false, length = 2000)
    private String content;
}
