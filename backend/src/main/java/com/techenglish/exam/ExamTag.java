package com.techenglish.exam;

/**
 * Fixed label taxonomy for exam papers. Stored as text on
 * {@link ExamPaper#getTag()}; the Chinese label rides along to the client so
 * list pages need no local mapping.
 */
public enum ExamTag {

    REAL_EXAM("真题"),
    MOCK("模拟卷"),
    UNIT("单元测试"),
    STAGE("阶段测试"),
    DAILY("日常练习");

    private final String label;

    ExamTag(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static ExamTag from(String value) {
        for (ExamTag tag : values()) {
            if (tag.name().equalsIgnoreCase(value == null ? null : value.trim())) {
                return tag;
            }
        }
        return null;
    }
}
