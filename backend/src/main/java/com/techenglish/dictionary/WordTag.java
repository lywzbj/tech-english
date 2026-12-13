package com.techenglish.dictionary;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

/**
 * 单词标签（如「高频」「数据库」），全局共享，不按用户隔离。
 * 名称全局唯一（同名软删后可重建）；删除走软删，历史 link 保持可追溯。
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "word_tag")
@SQLDelete(sql = "UPDATE word_tag SET deleted = 1 WHERE id = ?")
@SQLRestriction("deleted = 0")
public class WordTag extends BaseEntity {

    @Column(nullable = false, length = 40)
    private String name;
}
