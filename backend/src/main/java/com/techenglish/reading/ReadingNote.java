package com.techenglish.reading;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;

/**
 * One note the learner saved while reading. New notes are sentence analyses
 * generated in one AI call (phrases / collocations / grammar points / common
 * mistakes); the older PHRASE / COLLOCATION / GRAMMAR types are kept for rows
 * saved before that flow. Notes are scoped per (user, article); the selected
 * text keeps its article context so it can be reviewed later, and the AI
 * explanation is stored as a JSON document (see {@link ReadingNoteService}
 * for the schema and the server-injected source block).
 *
 * <p>Deleting a note soft-deletes the row. The unique key covers the text hash,
 * so re-saving a previously deleted note revives that row instead of inserting
 * a duplicate (see {@link ReadingNoteRepository#findAnyIncludingDeleted}).
 * Queries filter {@code deleted = 0} explicitly instead of using an entity-level
 * restriction: Hibernate's {@code merge()} would otherwise fail to see the
 * soft-deleted row and try to insert a duplicate primary key on revival.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "reading_note")
@SQLDelete(sql = "UPDATE reading_note SET deleted = 1 WHERE id = ?")
public class ReadingNote extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "article_id", nullable = false)
    private Long articleId;

    /** PHRASE / COLLOCATION / SENTENCE / GRAMMAR — see {@link ReadingNoteType}. */
    @Column(name = "note_type", nullable = false, length = 20)
    private String noteType;

    /** SHA-256 of the normalised selected text; backs the uniqueness constraint. */
    @Column(name = "text_hash", nullable = false, length = 64)
    private String textHash;

    @Column(name = "selected_text", nullable = false, columnDefinition = "TEXT")
    private String selectedText;

    @Column(name = "context_text", columnDefinition = "TEXT")
    private String contextText;

    /** Heading slug (h-xxx) of the section the selection sits in; jump target. */
    @Column(name = "heading_id", length = 200)
    private String headingId;

    /** Heading text, used as a fallback when the slug no longer resolves. */
    @Column(name = "heading_text", length = 240)
    private String headingText;

    @Column(length = 1000)
    private String memo;

    /** AI explanation JSON (translation/structure/grammarPoints/collocations/phrases/grammar). */
    @Column(name = "ai_json", columnDefinition = "TEXT")
    private String aiJson;

    @Column(name = "prompt_version", length = 40)
    private String promptVersion;

    @Column(length = 30)
    private String provider;

    @Column(length = 80)
    private String model;

    /** Grammar topic created from this note via 「加入语法闯关」. */
    @Column(name = "grammar_topic_id")
    private Long grammarTopicId;
}
