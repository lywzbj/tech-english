package com.techenglish.wordform;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLRestriction;

/**
 * One entry in the built-in word-form bank. The bank is global content (no
 * {@code user_id}); learner state lives in {@link WordFormProgress}.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "word_form_item")
@SQLRestriction("deleted = 0")
public class WordFormItem extends BaseEntity {

    /** Stable key, {@code category:direction:lemma}, so the seeder can upsert. */
    @Column(name = "item_key", nullable = false, length = 160)
    private String itemKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private WordFormCategory category;

    @Column(name = "item_level", nullable = false)
    private int level;

    @Column(nullable = false, length = 80)
    private String lemma;

    @Column(length = 80)
    private String hint;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String prompt;

    @Column(name = "options_json", nullable = false, columnDefinition = "TEXT")
    private String optionsJson = "[]";

    @Column(nullable = false, length = 120)
    private String answer;

    @Column(name = "accepted_json", nullable = false, columnDefinition = "TEXT")
    private String acceptedJson = "[]";

    @Column(columnDefinition = "TEXT")
    private String explanation;

    @Column(name = "example_en", columnDefinition = "TEXT")
    private String exampleEn;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
}
