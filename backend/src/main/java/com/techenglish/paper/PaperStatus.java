package com.techenglish.paper;

/** Lifecycle of a persisted paper. READY is terminal: its items are fixed. */
public enum PaperStatus {
    PENDING,
    PARTIAL,
    READY
}
