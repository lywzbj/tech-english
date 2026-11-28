package com.techenglish.paper;

/** Item difficulty snapshot; grammar rows store it as {@code question.difficulty_level} 1-4. */
public enum QuestionDifficulty {

    BASIC,
    MEDIUM,
    COMPLEX;

    /** 1-2 = basic, 3 = medium, 4 = complex; missing levels fall back to basic. */
    public static QuestionDifficulty fromLevel(Integer level) {
        if (level == null || level <= 2) {
            return BASIC;
        }
        return level == 3 ? MEDIUM : COMPLEX;
    }

    public int minLevel() {
        return switch (this) {
            case BASIC -> 1;
            case MEDIUM -> 3;
            case COMPLEX -> 4;
        };
    }

    public int maxLevel() {
        return switch (this) {
            case BASIC -> 2;
            case MEDIUM -> 3;
            case COMPLEX -> 4;
        };
    }
}
