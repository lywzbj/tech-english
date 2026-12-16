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
 * A user-created exam paper: title, one fixed {@link ExamTag} label and the
 * time limit. Questions are not owned rows — they live in the unified
 * {@code question} bank (domain {@code EXAM}) and attach through
 * {@link ExamPaperQuestion} with a per-paper score allocation;
 * {@code totalScore} is the sum, recomputed on every membership change.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "exam_paper")
public class ExamPaper extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 120)
    private String name;

    /** ExamTag name, e.g. {@code REAL_EXAM}. */
    @Column(nullable = false, length = 20)
    private String tag;

    /** Optional concept-knowledge node this paper is sourced from. */
    @Column(name = "concept_node_id")
    private Long conceptNodeId;

    @Column(name = "duration_minutes", nullable = false)
    private Integer durationMinutes;

    @Column(name = "total_score", nullable = false, precision = 6, scale = 2)
    private BigDecimal totalScore = BigDecimal.ZERO;
}
