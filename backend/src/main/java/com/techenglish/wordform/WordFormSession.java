package com.techenglish.wordform;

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

/** One word-form practice session owned by a learner. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "word_form_session")
@SQLRestriction("deleted = 0")
public class WordFormSession extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WordFormMode mode;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private WordFormCategory category;

    /** Requested difficulty filter, null means all levels. */
    @Column(name = "session_level")
    private Integer level;

    @Column(name = "total_questions", nullable = false)
    private int totalQuestions;

    @Column(name = "answered_count", nullable = false)
    private int answeredCount;

    @Column(name = "correct_count", nullable = false)
    private int correctCount;

    @Column(name = "finished_at")
    private Instant finishedAt;
}
