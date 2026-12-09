package com.techenglish.concept.note;

import java.util.Locale;

/** What the learner is adding to a concept lecture. Stored as text on the row. */
public enum ConceptNoteType {
    SUPPLEMENT,
    CORRECTION,
    QUESTION;

    /** Returns null for unknown input so the service can answer with a clear 400. */
    public static ConceptNoteType parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
