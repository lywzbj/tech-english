package com.techenglish.concept.exercise;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLRestriction;

import java.time.Instant;

/**
 * One submitted sitting of a concept-practice paper.
 *
 * <p>{@link com.techenglish.question.QuestionAttempt} is the append-only
 * per-question ledger used for wrong-question statistics. This row groups the
 * same submission into one reviewable record and stores the graded result
 * snapshot, so the learner can reopen exactly what they saw — including the
 * prompt, their answer, the correct answer and the explanation — even after the
 * paper is retried.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "concept_exercise_attempt")
@SQLRestriction("deleted = 0")
public class ConceptExerciseAttempt extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "set_id", nullable = false)
    private Long setId;

    @Column(nullable = false)
    private int score;

    @Column(name = "max_score", nullable = false)
    private int maxScore;

    @Column(nullable = false)
    private int percent;

    @Column(name = "correct_questions", nullable = false)
    private int correctQuestions;

    @Column(name = "total_questions", nullable = false)
    private int totalQuestions;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    /** Non-blocking warning from grading, e.g. the AI judge was unavailable. */
    @Column(length = 500)
    private String warning;

    /** Serialized {@code List<ResultItem>} from the submit response at grading time. */
    @Column(name = "results_json", nullable = false, columnDefinition = "MEDIUMTEXT")
    private String resultsJson;
}
