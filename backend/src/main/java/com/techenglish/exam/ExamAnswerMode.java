package com.techenglish.exam;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * How a composite sub-question is answered. Stored as text inside
 * {@code question.sub_questions_json}; legacy rows without the field infer
 * {@link #CHOICE} from non-empty options and {@link #FILL} otherwise.
 */
enum ExamAnswerMode {
    CHOICE,
    BANK_CHOICE,
    FILL,
    OPEN;

    static String normalise(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        for (ExamAnswerMode mode : values()) {
            if (mode.name().equals(upper)) {
                return upper;
            }
        }
        return null;
    }

    /**
     * Resolves the mode used for validation, display and grading. An explicit
     * valid mode wins; otherwise infer from the question type and shape.
     */
    static String effective(String type, String raw, List<String> options, List<String> wordBank) {
        String explicit = normalise(raw);
        if (explicit != null) {
            return explicit;
        }
        String normalisedType = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        boolean hasOptions = options != null && !options.isEmpty();
        boolean hasBank = wordBank != null && !wordBank.isEmpty();
        return switch (normalisedType) {
            case "DIALOGUE" -> hasBank && !hasOptions ? BANK_CHOICE.name() : FILL.name();
            case "WORD_FORM" -> FILL.name();
            default -> hasOptions ? CHOICE.name() : FILL.name();
        };
    }

    static Set<String> allowed(String type) {
        String normalisedType = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        return switch (normalisedType) {
            case "CLOZE" -> Set.of(CHOICE.name(), FILL.name());
            case "READING" -> Set.of(CHOICE.name(), FILL.name(), OPEN.name());
            case "DIALOGUE" -> Set.of(BANK_CHOICE.name(), FILL.name());
            case "WORD_FORM" -> Set.of(FILL.name());
            default -> Set.of(CHOICE.name(), FILL.name());
        };
    }

    static boolean isOpen(String raw) {
        return OPEN.name().equals(normalise(raw));
    }
}
