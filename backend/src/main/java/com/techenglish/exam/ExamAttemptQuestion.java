package com.techenglish.exam;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Per-question grading record of one attempt. Objective items are scored
 * locally ({@code RULE}), writing items by the model ({@code AI}).
 * {@code correct} is null only when the AI verdict was missing — the item then
 * scores 0 and the {@code feedback} text says so.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "exam_attempt_question")
public class ExamAttemptQuestion extends BaseEntity {

    public static final String JUDGED_BY_RULE = "RULE";
    public static final String JUDGED_BY_AI = "AI";

    @Column(name = "attempt_id", nullable = false)
    private Long attemptId;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "question_key", nullable = false, length = 80)
    private String questionKey;

    @Column(columnDefinition = "TEXT")
    private String answer;

    @Column(name = "max_score", nullable = false, precision = 6, scale = 2)
    private BigDecimal maxScore;

    @Column(nullable = false, precision = 6, scale = 2)
    private BigDecimal score = BigDecimal.ZERO;

    @Column
    private Boolean correct;

    @Column(name = "judged_by", nullable = false, length = 10)
    private String judgedBy = JUDGED_BY_RULE;

    @Column(columnDefinition = "TEXT")
    private String feedback;
}
