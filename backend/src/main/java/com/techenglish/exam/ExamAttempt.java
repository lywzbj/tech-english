package com.techenglish.exam;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One sitting of a paper: created on start, closed on submit. Multiple attempts
 * per paper are kept as history. {@code score} stays null until grading lands.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "exam_attempt")
public class ExamAttempt extends BaseEntity {

    public static final String STATUS_IN_PROGRESS = "IN_PROGRESS";
    public static final String STATUS_SUBMITTED = "SUBMITTED";

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "exam_paper_id", nullable = false)
    private Long examPaperId;

    @Column(nullable = false, length = 20)
    private String status = STATUS_IN_PROGRESS;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "elapsed_seconds")
    private Integer elapsedSeconds;

    /** 1 when the paper was submitted after the deadline (inside the server grace window). */
    @Column(nullable = false)
    private Integer overtime = 0;

    @Column(precision = 6, scale = 2)
    private BigDecimal score;

    @Column(name = "total_score", nullable = false, precision = 6, scale = 2)
    private BigDecimal totalScore = BigDecimal.ZERO;

    /** 开考时的题目快照 JSON；历史成绩与判分只读它，不再读试卷当前题目。 */
    @Column(name = "question_snapshot_json", columnDefinition = "TEXT")
    private String questionSnapshotJson;
}
