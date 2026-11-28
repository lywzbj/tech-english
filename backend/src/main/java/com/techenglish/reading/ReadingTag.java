package com.techenglish.reading;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * User-manageable tag. The store serves two dimensions: reading document types
 * (雅思学术 / 技术文档 / ...) and grammar paper difficulties (基础卷 / 进阶卷 / 挑战卷).
 * A document tag may bind to a legacy {@link ReadingSourceType} so imported/seeded
 * pipelines keep working; tags without a binding are stored as CUSTOM on the article.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "reading_tag")
public class ReadingTag extends BaseEntity {

    @Column(nullable = false, length = 40)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", length = 20)
    private ReadingSourceType sourceType;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    /** DOC_TYPE (reading document type) or PAPER_DIFFICULTY (grammar paper difficulty). */
    @Column(name = "tag_group", nullable = false, length = 32)
    private String tagGroup = TagGroup.DOC_TYPE.name();

    /** Stable identifier for system tags (BASIC/MEDIUM/CHALLENGE); null for user tags. */
    @Column(name = "tag_code", length = 32)
    private String tagCode;
}
