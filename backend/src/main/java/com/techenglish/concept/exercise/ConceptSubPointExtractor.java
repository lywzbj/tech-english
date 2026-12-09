package com.techenglish.concept.exercise;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Derives stable sub-knowledge-point labels from a lecture's level-2 headings.
 *
 * <p>The concept tree gives one knowledge node per lecture (for example
 * 「名词：可数性、复数与所有格」). Its lecture already splits the topic into
 * sections such as 「可数名词与不可数名词」「名词的复数」「名词所有格」. Using those
 * headings keeps the labels stable across generations without adding a second
 * editor or a hand-maintained taxonomy.
 *
 * <p>Generic headings (learning goals, common mistakes, quick reference,
 * self-test) are not knowledge points and are skipped. When a lecture has no
 * usable headings, the node name becomes the single fallback label.
 */
final class ConceptSubPointExtractor {

    static final int MAX_LABEL_CHARS = 120;
    private static final int MAX_SUB_POINTS = 12;

    private static final Pattern H2 = Pattern.compile("^##\\s+(.+?)\\s*#*\\s*$");
    private static final Pattern CHINESE_NUMBERING =
            Pattern.compile("^[一二三四五六七八九十百零〇]+[、.．]\\s*");
    private static final Pattern CHAPTER_NUMBERING =
            Pattern.compile("^第[一二三四五六七八九十百零〇]+[章节部分]\\s*[、.：:]?\\s*");
    private static final Pattern PAREN_NUMBERING =
            Pattern.compile("^[（(][一二三四五六七八九十百零〇\\d]+[）)]\\s*[、.．]?\\s*");
    private static final Pattern ARABIC_NUMBERING =
            Pattern.compile("^\\d+(?:\\.\\d+)*[.、．)]\\s*");

    /** Headings that organize the lecture rather than name a testable point. */
    private static final Set<String> GENERIC_HEADINGS = Set.of(
            "学习目标", "学习重点", "学习建议", "知识地图", "本章导读", "导读",
            "常见错误", "常见错误清单", "易错点", "易混辨析", "一页速查", "速查表",
            "自测", "练习", "练习题", "课后练习", "小结", "本章小结", "总结",
            "要点回顾", "复习", "参考答案");

    private ConceptSubPointExtractor() {
    }

    static List<String> fromLecture(String markdown, String fallbackName) {
        Set<String> labels = new LinkedHashSet<>();
        if (markdown != null && !markdown.isBlank()) {
            for (String line : markdown.split("\\R")) {
                var matcher = H2.matcher(line);
                if (!matcher.matches()) {
                    continue;
                }
                String label = cleanLabel(matcher.group(1));
                if (label != null && !isGeneric(label)) {
                    labels.add(label);
                }
                if (labels.size() >= MAX_SUB_POINTS) {
                    break;
                }
            }
        }
        if (labels.isEmpty()) {
            String fallback = cleanLabel(fallbackName);
            labels.add(fallback == null ? "整体理解" : fallback);
        }
        return List.copyOf(labels);
    }

    static String cleanLabel(String raw) {
        if (raw == null) {
            return null;
        }
        String label = raw.strip()
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .strip();
        label = CHAPTER_NUMBERING.matcher(label).replaceFirst("");
        label = CHINESE_NUMBERING.matcher(label).replaceFirst("");
        label = PAREN_NUMBERING.matcher(label).replaceFirst("");
        label = ARABIC_NUMBERING.matcher(label).replaceFirst("");
        label = label.strip();
        if (label.isEmpty()) {
            return null;
        }
        return label.length() <= MAX_LABEL_CHARS ? label : label.substring(0, MAX_LABEL_CHARS);
    }

    private static boolean isGeneric(String label) {
        String key = label.replaceAll("[\\s、，,。.：:；;（）()]", "")
                .toLowerCase(Locale.ROOT);
        for (String generic : GENERIC_HEADINGS) {
            if (key.equals(generic) || key.startsWith("常见错误")) {
                return true;
            }
        }
        return false;
    }

    /** Canonical form used to match a model-returned label to the allowed list. */
    static String match(String raw, List<String> allowed) {
        if (raw == null || raw.isBlank() || allowed.isEmpty()) {
            return null;
        }
        String cleaned = cleanLabel(raw);
        if (cleaned == null) {
            return null;
        }
        for (String label : allowed) {
            if (label.equals(cleaned)) {
                return label;
            }
        }
        // Tolerate decoration the model may add back (numbering, punctuation,
        // 「」/《》 quotes). Prefer the longest matching label so a short heading
        // such as 名词 cannot swallow a longer one such as 名词所有格.
        String normalized = normalize(cleaned);
        String best = null;
        for (String label : allowed) {
            String allowedNormalized = normalize(label);
            if (allowedNormalized.equals(normalized)) {
                return label;
            }
            if (allowedNormalized.length() >= 4
                    && normalized.startsWith(allowedNormalized)
                    && (best == null || label.length() > best.length())) {
                best = label;
            }
        }
        return best;
    }

    private static String normalize(String value) {
        return value.replaceAll("[\\s、，,。.：:；;（）()「」《》\"'‘’“”]", "")
                .toLowerCase(Locale.ROOT);
    }
}
