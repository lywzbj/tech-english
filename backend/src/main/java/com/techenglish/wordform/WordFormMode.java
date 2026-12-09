package com.techenglish.wordform;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** How a word-form session selected its items. */
public enum WordFormMode {

    CATEGORY("分类专项"),
    MIXED("综合训练"),
    MISTAKE("错题重练");

    private final String label;

    WordFormMode(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static Optional<WordFormMode> fromCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = code.strip().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(value -> value.name().equals(normalized)).findFirst();
    }
}
