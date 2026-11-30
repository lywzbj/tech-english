package com.techenglish.exam;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** Join row: one bank question attached to one paper with its score allocation. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "exam_paper_question",
        uniqueConstraints = @UniqueConstraint(name = "uk_epq_paper_question",
                columnNames = {"exam_paper_id", "question_id"}))
public class ExamPaperQuestion extends BaseEntity {

    @Column(name = "exam_paper_id", nullable = false)
    private Long examPaperId;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    /** Points this question is worth on this paper. */
    @Column(nullable = false, precision = 6, scale = 2)
    private BigDecimal score;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;
}
