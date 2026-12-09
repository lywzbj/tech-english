package com.techenglish.concept.exercise;

/**
 * Per-learner performance on one sub-knowledge-point label.
 *
 * <p>Weight uses Laplace smoothing so a point that was never practised still
 * gets some coverage, while a point answered wrong repeatedly climbs toward
 * three times the baseline. The service turns these weights into an item
 * allocation for the next AI-generated paper.
 *
 * @param label    exact lecture heading, e.g. 名词所有格
 * @param attempts graded question attempts (all top-level items)
 * @param correct  attempts answered correctly
 */
record ConceptSubPointStats(String label, int attempts, int correct) {

    int wrong() {
        return Math.max(0, attempts - correct);
    }

    /** Whole percent, or {@code null} when the point has never been practised. */
    Integer accuracy() {
        if (attempts == 0) {
            return null;
        }
        return (int) Math.round(correct * 100.0 / attempts);
    }

    /**
     * 1.0 (always correct) to 3.0 (always wrong), with a small prior so an
     * unpractised point (1.5) still receives some coverage.
     */
    double weight() {
        return 1.0 + 2.0 * ((wrong() + 0.5) / (attempts + 2.0));
    }

    /** A point needs at least two attempts before it is called weak. */
    boolean weak() {
        Integer accuracy = accuracy();
        return accuracy != null && attempts >= 2 && accuracy < 70;
    }
}
