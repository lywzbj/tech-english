package com.techenglish.wordform;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * The nine word-form skills this module drills. {@code group} is only used to
 * group cards on the home page; {@code seedFile} points at the classpath JSON
 * bank under {@code seed/word-forms/}.
 *
 * <p>Prompts are generated from the category so all items share the same
 * wording, e.g. "写出动词 go 的过去式". The {@code direction} field is only
 * meaningful for {@link #ADJ_ADVERB}: adjective → adverb by default, or
 * adverb → adjective when it is {@link #DIRECTION_ADV_TO_ADJ}.
 */
public enum WordFormCategory {

    NOUN_PLURAL("名词复数", "名词", "规则变化、-s/-es、-f/-fe 与不规则复数", "noun-plural.json"),
    NOUN_COUNTABILITY("可数与不可数", "名词", "可数、不可数与一词两用的判断", "noun-countability.json"),
    ADJ_ADVERB("形容词 ↔ 副词", "形容词与副词", "形容词与副词的双向转换", "adj-adverb.json"),
    VERB_PAST("动词过去式", "动词", "规则 -ed 与不规则过去式", "verb-past.json"),
    VERB_PAST_PARTICIPLE("过去分词", "动词", "规则与不规则过去分词", "verb-past-participle.json"),
    VERB_THIRD_PERSON("第三人称单数", "动词", "一般现在时第三人称单数", "verb-third-person.json"),
    VERB_PRESENT_PARTICIPLE("现在分词", "动词", "-ing 形式：去 e、双写与 -ie", "verb-present-participle.json"),
    ADJ_COMPARATIVE("形容词比较级", "形容词与副词", "-er、more 与不规则比较级", "adj-comparative.json"),
    ADJ_SUPERLATIVE("形容词最高级", "形容词与副词", "-est、most 与不规则最高级", "adj-superlative.json");

    public static final String DIRECTION_ADJ_TO_ADV = "ADJ_TO_ADV";
    public static final String DIRECTION_ADV_TO_ADJ = "ADV_TO_ADJ";

    private final String label;
    private final String group;
    private final String description;
    private final String seedFile;

    WordFormCategory(String label, String group, String description, String seedFile) {
        this.label = label;
        this.group = group;
        this.description = description;
        this.seedFile = seedFile;
    }

    public String getLabel() {
        return label;
    }

    public String getGroup() {
        return group;
    }

    public String getDescription() {
        return description;
    }

    public String getSeedFile() {
        return seedFile;
    }

    public String prompt(String lemma, String hint, String direction) {
        String word = withHint(lemma, hint);
        return switch (this) {
            case NOUN_PLURAL -> "写出 " + word + " 的复数形式";
            case NOUN_COUNTABILITY -> "判断 " + word + " 是可数名词还是不可数名词";
            case ADJ_ADVERB -> DIRECTION_ADV_TO_ADJ.equalsIgnoreCase(direction)
                    ? "写出副词 " + word + " 的形容词形式"
                    : "写出形容词 " + word + " 的副词形式";
            case VERB_PAST -> "写出动词 " + word + " 的过去式";
            case VERB_PAST_PARTICIPLE -> "写出动词 " + word + " 的过去分词";
            case VERB_THIRD_PERSON -> "写出动词 " + word + " 的第三人称单数形式";
            case VERB_PRESENT_PARTICIPLE -> "写出动词 " + word + " 的现在分词（-ing 形式）";
            case ADJ_COMPARATIVE -> "写出形容词 " + word + " 的比较级";
            case ADJ_SUPERLATIVE -> "写出形容词 " + word + " 的最高级";
        };
    }

    /** Countability items with a third "both" option need a matching prompt. */
    public String countabilityPrompt(String lemma, String hint, boolean threeOptions) {
        String word = withHint(lemma, hint);
        return threeOptions
                ? "判断 " + word + " 是可数名词、不可数名词，还是既可数又不可数"
                : "判断 " + word + " 是可数名词还是不可数名词";
    }

    private static String withHint(String lemma, String hint) {
        return hint == null || hint.isBlank() ? lemma : lemma + "（" + hint.strip() + "）";
    }

    public static Optional<WordFormCategory> fromCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = code.strip().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(value -> value.name().equals(normalized)).findFirst();
    }
}
