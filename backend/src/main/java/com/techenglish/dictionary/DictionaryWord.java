package com.techenglish.dictionary;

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
 * 全局英文单词缓存（dictionary_word）。
 *
 * <p>同一词头按词典类型可各存一行；{@code definitionSource} 标注释义来源，
 * {@code entryId} 保留词典原始词条 id（离线正数 id 或在线负数合成 id），
 * 缓存命中时原样返回，避免单词标签等依赖 id 的关联在缓存前后变化。</p>
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "dictionary_word")
public class DictionaryWord extends BaseEntity {

    @Column(name = "entry_id", nullable = false)
    private Long entryId;

    @Column(nullable = false, length = 120)
    private String word;

    @Column(name = "word_lower", nullable = false, length = 120)
    private String wordLower;

    @Enumerated(EnumType.STRING)
    @Column(name = "dictionary_type", nullable = false, length = 20)
    private DictionaryType dictionaryType;

    /** 释义来源：youdao-online / youdao-offline 等。 */
    @Column(name = "definition_source", nullable = false, length = 40)
    private String definitionSource;

    @Column(length = 20)
    private String language;

    @Column(length = 20)
    private String direction;

    @Column(name = "phonetic_uk", length = 80)
    private String phoneticUk;

    @Column(name = "phonetic_us", length = 80)
    private String phoneticUs;

    @Column(name = "phonetics_json", columnDefinition = "TEXT")
    private String phoneticsJson;

    @Column(name = "senses_json", columnDefinition = "TEXT")
    private String sensesJson;

    @Column(name = "exam_types_json", columnDefinition = "TEXT")
    private String examTypesJson;

    @Column(name = "word_forms_json", columnDefinition = "TEXT")
    private String wordFormsJson;

    @Column(name = "phrases_json", columnDefinition = "TEXT")
    private String phrasesJson;

    @Column(name = "synonyms_json", columnDefinition = "TEXT")
    private String synonymsJson;
}
