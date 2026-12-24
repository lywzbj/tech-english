package com.techenglish.concept.exercise;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;

/**
 * One private note the learner attached to a question inside a stored attempt
 * record. The attempt snapshot itself is immutable and owned by one user; the
 * note also carries {@code user_id} and every query filters by the current user,
 * so notes stay private to their author.
 *
 * <p>Deleting a note soft-deletes the row. The unique key covers
 * {@code (user_id, attempt_id, question_index)}, so re-adding a note after a
 * delete revives that row instead of colliding with the unique index. Queries
 * filter {@code deleted = 0} explicitly: Hibernate's {@code merge()} would
 * otherwise fail to see the soft-deleted row on revival.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "concept_exercise_note")
@SQLDelete(sql = "UPDATE concept_exercise_note SET deleted = 1 WHERE id = ?")
public class ConceptExerciseNote extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "attempt_id", nullable = false)
    private Long attemptId;

    /** Zero-based question index within the attempt snapshot ({@code ResultItem.index}). */
    @Column(name = "question_index", nullable = false)
    private int questionIndex;

    @Column(nullable = false, length = 2000)
    private String content;
}
