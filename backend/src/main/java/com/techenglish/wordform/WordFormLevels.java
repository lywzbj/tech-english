package com.techenglish.wordform;

import com.techenglish.common.ApiException;

/** Three difficulty bands used by the category cards and the session filter. */
public final class WordFormLevels {

    public static final int MIN = 1;
    public static final int MAX = 3;

    private WordFormLevels() {
    }

    public static String label(Integer level) {
        if (level == null) {
            return "全部难度";
        }
        return switch (level) {
            case 1 -> "基础";
            case 2 -> "进阶";
            case 3 -> "挑战";
            default -> "未知";
        };
    }

    public static void validate(Integer level) {
        if (level != null && (level < MIN || level > MAX)) {
            throw ApiException.badRequest("WORD_FORM_LEVEL_INVALID", "难度不合法");
        }
    }
}
