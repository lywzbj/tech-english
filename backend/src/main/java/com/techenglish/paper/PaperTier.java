package com.techenglish.paper;

/** Three staged grammar challenge papers: basic → medium → challenge. */
public enum PaperTier {

    BASIC(1, "BASIC", "基础卷"),
    MEDIUM(2, "MEDIUM", "进阶卷"),
    CHALLENGE(3, "CHALLENGE", "挑战卷");

    private final int tier;
    private final String code;
    private final String defaultTitle;

    PaperTier(int tier, String code, String defaultTitle) {
        this.tier = tier;
        this.code = code;
        this.defaultTitle = defaultTitle;
    }

    public int tier() {
        return tier;
    }

    /** Stable code bound to the managed {@code PAPER_DIFFICULTY} tag; renames keep working. */
    public String code() {
        return code;
    }

    public String defaultTitle() {
        return defaultTitle;
    }

    public static PaperTier ofTier(int tier) {
        for (PaperTier value : values()) {
            if (value.tier == tier) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown paper tier: " + tier);
    }
}
