package com.techenglish.reading;

import java.util.Locale;

/** What the learner selected when saving a reading note. Stored as text on the row. */
public enum ReadingNoteType {
    PHRASE,
    COLLOCATION,
    SENTENCE,
    GRAMMAR;

    /** Returns null for unknown input so the service can answer with a clear 400. */
    public static ReadingNoteType parse(String value) {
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
