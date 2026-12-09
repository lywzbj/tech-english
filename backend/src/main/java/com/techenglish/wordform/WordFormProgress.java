package com.techenglish.wordform;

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
 * Per-learner, per-item cumulative progress.
 *
 * <p>Mistake-book rule: an item is in the book while
 * {@code everWrong && consecutiveCorrect < 2}. A wrong answer resets the
 * streak; two consecutive correct answers clear it.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "word_form_progress")
@SQLRestriction("deleted = 0")
public class WordFormProgress extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "correct_count", nullable = false)
    private int correctCount;

    @Column(name = "consecutive_correct", nullable = false)
    private int consecutiveCorrect;

    @Column(name = "ever_wrong", nullable = false)
    private boolean everWrong;

    @Column(name = "last_correct")
    private Boolean lastCorrect;

    @Column(name = "last_practiced_at")
    private Instant lastPracticedAt;
}
