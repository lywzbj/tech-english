package com.techenglish.concept;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLRestriction;

/**
 * One node in the global concept-knowledge tree. The tree is shared by every
 * logged-in account (like grammar topics and reading tags), so the row has no
 * {@code user_id}. {@code parentId} is the adjacency edge; {@code path} is the
 * materialised ancestor path (root {@code /}, a child of node 1 is {@code /1/})
 * used for subtree queries, moves and cycle checks.
 *
 * <p>Deletion is a physical delete and is only allowed for leaves; soft-deleted
 * rows would otherwise block the {@code (parent_id, name)} unique index when a
 * user re-creates a node with the same name. The inherited {@code deleted} flag
 * is still mapped because every entity extends {@link BaseEntity}.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "concept_node")
@SQLRestriction("deleted = 0")
public class ConceptNode extends BaseEntity {

    /** Null only for the single root row. */
    @Column(name = "parent_id")
    private Long parentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "node_type", nullable = false, length = 20)
    private ConceptNodeType nodeType;

    /** Trimmed, whitespace-collapsed, NFC-normalised name. Unique among siblings. */
    @Column(nullable = false, length = 120)
    private String name;

    /** Short overview shown on the concept page; null for ROOT and DIRECTORY. */
    @Column(length = 500)
    private String summary;

    /** Lecture body for KNOWLEDGE nodes; null for ROOT and DIRECTORY. */
    @Column(name = "content_md", columnDefinition = "TEXT")
    private String contentMd;

    /** Ancestor id path excluding this node: root {@code /}, child of root {@code /1/}. */
    @Column(nullable = false, length = 500)
    private String path;

    /** Root is 0; its children are 1. */
    @Column(nullable = false)
    private int depth;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
}
