package com.techenglish.paper;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Persisted paper header. Grammar challenge papers use {@code paperType=GRAMMAR_CHALLENGE}
 * and {@code ownerType=GRAMMAR_TOPIC}; the generic columns keep the table reusable for a
 * future paper module. Once status reaches READY the paper is immutable content.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "paper",
        uniqueConstraints = @UniqueConstraint(name = "uk_paper_owner_tier",
                columnNames = {"paper_type", "owner_type", "owner_id", "tier"}))
public class Paper extends BaseEntity {

    public static final String TYPE_GRAMMAR_CHALLENGE = "GRAMMAR_CHALLENGE";
    public static final String OWNER_GRAMMAR_TOPIC = "GRAMMAR_TOPIC";
    public static final String SOURCE_AI = "AI";
    public static final String SOURCE_SEED = "SEED";

    @Column(name = "paper_type", nullable = false, length = 32)
    private String paperType;

    @Column(name = "owner_type", nullable = false, length = 32)
    private String ownerType;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(nullable = false)
    private int tier;

    /** Managed tag from the PAPER_DIFFICULTY group; renames stay visible via the tag. */
    @Column(name = "difficulty_tag_id", nullable = false)
    private Long difficultyTagId;

    @Column(name = "total_points", nullable = false)
    private int totalPoints = PaperProfiles.TOTAL_POINTS;

    @Column(name = "target_question_count", nullable = false)
    private int targetQuestionCount;

    @Column(name = "question_count", nullable = false)
    private int questionCount;

    @Column(name = "basic_count", nullable = false)
    private int basicCount;

    @Column(name = "medium_count", nullable = false)
    private int mediumCount;

    @Column(name = "complex_count", nullable = false)
    private int complexCount;

    @Column(name = "hard_word_count", nullable = false)
    private int hardWordCount;

    /** PENDING / PARTIAL / READY. */
    @Column(nullable = false, length = 20)
    private String status = PaperStatus.PENDING.name();

    /** AI / SEED. A SEED paper is a fixed fallback, never upgraded in place. */
    @Column(nullable = false, length = 10)
    private String source = SOURCE_AI;

    @Column(name = "prompt_version", length = 40)
    private String promptVersion;

    @Column(length = 30)
    private String provider;

    @Column(length = 80)
    private String model;
}
