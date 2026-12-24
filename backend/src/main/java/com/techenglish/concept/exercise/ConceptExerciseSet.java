package com.techenglish.concept.exercise;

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

import java.time.Instant;

/**
 * One AI-generated concept-practice paper owned by a learner. Questions live in
 * the unified {@code question} table with {@code concept_set_id}; this row keeps
 * the set-level metadata and the aggregate practice result.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "concept_exercise_set")
@SQLRestriction("deleted = 0")
public class ConceptExerciseSet extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "concept_node_id", nullable = false)
    private Long conceptNodeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ConceptExerciseDifficulty difficulty;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ConceptExerciseMode mode = ConceptExerciseMode.FULL;

    @Column(name = "total_questions", nullable = false)
    private int totalQuestions;

    @Column(name = "max_score", nullable = false)
    private int maxScore;

    @Column(name = "learner_level", length = 10)
    private String learnerLevel;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "best_score")
    private Integer bestScore;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Column(length = 30)
    private String provider;

    @Column(length = 80)
    private String model;

    @Column(name = "prompt_version", length = 40)
    private String promptVersion;

    /** 未交卷作答快照：answers 的 JSON；交卷时清空。 */
    @Column(name = "draft_answers_json", columnDefinition = "MEDIUMTEXT")
    private String draftAnswersJson;

    /** 上次停留在第几题（0 基），用于恢复作答位置。 */
    @Column(name = "draft_question_index")
    private Integer draftQuestionIndex;

    @Column(name = "draft_updated_at")
    private Instant draftUpdatedAt;
}
