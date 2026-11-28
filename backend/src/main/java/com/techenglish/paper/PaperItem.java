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
 * One fixed item of a paper. {@code points} and {@code difficulty} are snapshots:
 * later bank changes must not alter an already generated paper.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "paper_item",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_paper_item_seq", columnNames = {"paper_id", "seq_no"}),
                @UniqueConstraint(name = "uk_paper_item_question", columnNames = {"paper_id", "question_id"})
        })
public class PaperItem extends BaseEntity {

    @Column(name = "paper_id", nullable = false)
    private Long paperId;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "seq_no", nullable = false)
    private int seqNo;

    @Column(nullable = false)
    private int points;

    /** BASIC / MEDIUM / COMPLEX. */
    @Column(nullable = false, length = 16)
    private String difficulty;

    /** JSON array of hard words returned by the generator; empty for seed items. */
    @Column(name = "hard_words_json", columnDefinition = "TEXT")
    private String hardWordsJson;
}
