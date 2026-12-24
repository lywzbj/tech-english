package com.techenglish.review;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLRestriction;

import java.time.LocalDate;

/**
 * 一个用户在一个概念知识点上的学习/回顾状态。
 *
 * <p>日期按应用时区（Asia/Shanghai）计算，用于「今日学习」页判断
 * “昨天学过”“按艾宾浩斯曲线到期”，并保存下一次回顾日期。
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "concept_study_state",
        uniqueConstraints = @UniqueConstraint(name = "uk_concept_study_state_user_node",
                columnNames = {"user_id", "concept_node_id"}))
@SQLRestriction("deleted = 0")
public class ConceptStudyState extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "concept_node_id", nullable = false)
    private Long conceptNodeId;

    @Column(name = "first_studied_on", nullable = false)
    private LocalDate firstStudiedOn;

    @Column(name = "last_studied_on", nullable = false)
    private LocalDate lastStudiedOn;

    /** 已完成的艾宾浩斯复习阶段数；0 表示刚学完，下一次在 1 天后。 */
    @Column(name = "review_stage", nullable = false)
    private int reviewStage;

    @Column(name = "next_review_on", nullable = false)
    private LocalDate nextReviewOn;

    @Column(name = "review_count", nullable = false)
    private int reviewCount;
}
