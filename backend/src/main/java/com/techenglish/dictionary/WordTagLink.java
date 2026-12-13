package com.techenglish.dictionary;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;

/**
 * 单词与标签的关联（word_tag_link）。word_id 是只读词库 youdao.db 的 words.id，
 * 词库不在主库中，所以只存整数、不加外键；word_head 冗余词头，标签下的词列表
 * 不需要回查词库即可展示。软删后的行不能被 {@code @SQLRestriction} 隐藏，
 * 否则整组覆盖时 Hibernate {@code merge} 看不到待复活的行（同 {@link com.techenglish.concept.note.ConceptNote}）。
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "word_tag_link")
@SQLDelete(sql = "UPDATE word_tag_link SET deleted = 1 WHERE id = ?")
public class WordTagLink extends BaseEntity {

    @Column(name = "word_id", nullable = false)
    private Long wordId;

    @Column(name = "word_head", nullable = false, length = 120)
    private String wordHead;

    @Column(name = "tag_id", nullable = false)
    private Long tagId;
}
