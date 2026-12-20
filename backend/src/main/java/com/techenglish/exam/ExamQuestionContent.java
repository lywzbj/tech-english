package com.techenglish.exam;

import com.techenglish.question.QuestionType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Rules shared by AI-import drafts, manually added questions and edits of saved
 * questions. Keeping one validator means the review page and the server accept
 * exactly the same shapes.
 */
final class ExamQuestionContent {

    static final Set<String> ALLOWED_TYPES = Set.of(
            "MCQ", "TRUE_FALSE", "FILL_BLANK", "WRITING",
            "CLOZE", "READING", "DIALOGUE", "WORD_FORM");

    private static final BigDecimal MAX_SCORE = new BigDecimal("100");

    private ExamQuestionContent() {
    }

    static List<String> validate(ExamApiDtos.DraftItem item, boolean strict) {
        List<String> issues = new ArrayList<>();
        String type = normaliseType(item.type());
        if (type == null) {
            issues.add("题型无效（可选 MCQ / TRUE_FALSE / FILL_BLANK / WRITING / CLOZE / READING / DIALOGUE / WORD_FORM）");
            return issues;
        }
        if (item.prompt() == null || item.prompt().isBlank()) {
            issues.add("题干为空");
        }
        boolean composite = QuestionType.isComposite(type);
        if (!composite && (item.score() == null || item.score().compareTo(BigDecimal.ZERO) <= 0
                || item.score().compareTo(MAX_SCORE) > 0)) {
            issues.add("分值需在 0.5–100 之间");
        }
        boolean blankishAnswer = item.answer() == null || item.answer().isBlank();
        switch (type) {
            case "MCQ" -> {
                List<String> options = cleanOptions(item.options());
                if (options.size() < 2) {
                    issues.add("选择题至少需要 2 个选项");
                } else if (blankishAnswer) {
                    issues.add("缺少正确答案");
                } else if (options.stream().noneMatch(option -> sameText(option, item.answer()))) {
                    issues.add("正确答案必须是选项之一");
                }
                if (options.size() != 4) {
                    issues.add((strict ? "选择题应有 4 个选项，当前 " : "选择题通常 4 个选项，当前 ") + options.size() + " 个");
                }
            }
            case "TRUE_FALSE" -> {
                if (blankishAnswer) {
                    issues.add("判断题缺少答案");
                } else if (!sameText(item.answer(), "TRUE") && !sameText(item.answer(), "FALSE")) {
                    issues.add("判断题答案只能是 TRUE 或 FALSE");
                }
            }
            case "FILL_BLANK" -> {
                if (blankishAnswer) {
                    issues.add("填空题缺少参考答案");
                }
            }
            case "WRITING" -> {
                if (blankishAnswer) {
                    issues.add("写作题需要一份参考范文用于 AI 评分");
                }
            }
            case "CLOZE", "READING", "DIALOGUE", "WORD_FORM" ->
                    issues.addAll(validateComposite(item, strict, type));
            default -> {
            }
        }
        return issues;
    }

    private static List<String> validateComposite(ExamApiDtos.DraftItem item, boolean strict, String type) {
        List<String> issues = new ArrayList<>();
        if (item.material() == null || item.material().isBlank()) {
            issues.add("复合题缺少共享材料（短文/文章/对话原文）");
        }
        List<String> bank = cleanWordBank(item.wordBank());
        if ("WORD_FORM".equals(type) && bank.isEmpty()) {
            issues.add("方框选词题缺少方框中的单词");
        }
        List<ExamApiDtos.SubQuestion> subs = item.subQuestions() == null ? List.of() : item.subQuestions();
        if (subs.isEmpty()) {
            issues.add("复合题至少需要 1 个小题");
            return issues;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < subs.size(); i++) {
            ExamApiDtos.SubQuestion sub = subs.get(i);
            String label = "第 " + (i + 1) + " 小题";
            if (sub == null) {
                issues.add(label + "为空");
                continue;
            }
            List<String> options = cleanOptions(sub.options());
            String rawMode = sub.answerMode();
            String mode = ExamAnswerMode.effective(type, rawMode, options, bank);
            if (rawMode != null && !rawMode.isBlank() && ExamAnswerMode.normalise(rawMode) == null) {
                issues.add(label + "的作答方式无效");
            } else if (!ExamAnswerMode.allowed(type).contains(mode)) {
                issues.add(label + "的作答方式不适用于该题型");
            }
            boolean subAnswerBlank = sub.answer() == null || sub.answer().isBlank();
            if (subAnswerBlank) {
                issues.add(label + "缺少答案");
            }
            switch (mode) {
                case "CHOICE" -> {
                    if (options.size() < 2) {
                        issues.add(label + "有选项但不足 2 个");
                    } else if (!subAnswerBlank && options.stream().noneMatch(option -> sameText(option, sub.answer()))) {
                        issues.add(label + "的答案必须是其选项之一");
                    }
                }
                case "BANK_CHOICE" -> {
                    if (bank.isEmpty()) {
                        issues.add(label + "需要句框中的备选句子");
                    } else if (!options.isEmpty()) {
                        issues.add(label + "使用共享句框时不应再填写独立选项");
                    } else if (!subAnswerBlank && bank.stream().noneMatch(option -> sameText(option, sub.answer()))) {
                        issues.add(label + "的答案必须是句框中的一项");
                    }
                }
                case "FILL", "OPEN" -> {
                    if (!options.isEmpty()) {
                        issues.add(label + "为填空题/开放题时不应有选项");
                    }
                }
                default -> {
                }
            }
            if (sub.score() == null || sub.score().compareTo(BigDecimal.ZERO) <= 0
                    || sub.score().compareTo(MAX_SCORE) > 0) {
                issues.add(label + "分值无效");
            } else {
                sum = sum.add(sub.score());
            }
        }
        if (sum.compareTo(MAX_SCORE) > 0) {
            issues.add("各小题分值之和超过 100 分");
        }
        if (!strict && item.score() != null && item.score().compareTo(sum) != 0) {
            issues.add("小节总分按小题之和重算为 " + sum.stripTrailingZeros().toPlainString() + " 分");
        }
        return issues;
    }

    /** Normalises every stored sub-question and writes an explicit answerMode. */
    static List<ExamApiDtos.SubQuestion> normaliseSubQuestions(
            String type, List<ExamApiDtos.SubQuestion> subs, List<String> wordBank) {
        if (subs == null) {
            return List.of();
        }
        List<String> bank = cleanWordBank(wordBank);
        List<ExamApiDtos.SubQuestion> out = new ArrayList<>();
        for (ExamApiDtos.SubQuestion sub : subs) {
            if (sub == null) {
                continue;
            }
            List<String> options = cleanOptions(sub.options()).stream().map(String::strip).toList();
            String mode = ExamAnswerMode.effective(type, sub.answerMode(), options, bank);
            out.add(new ExamApiDtos.SubQuestion(
                    sub.stem() == null ? "" : sub.stem().strip(),
                    options,
                    sub.answer() == null ? "" : sub.answer().strip(),
                    sub.explanation() == null ? "" : sub.explanation().strip(),
                    sub.score(),
                    mode));
        }
        return out;
    }

    static List<String> cleanWordBank(List<String> wordBank) {
        return cleanOptions(wordBank).stream().map(String::strip).toList();
    }

    static List<String> questionableOptions(ExamApiDtos.DraftItem item) {
        String type = normaliseType(item.type());
        if ("MCQ".equals(type)) {
            return item.options() == null ? List.of()
                    : item.options().stream().filter(option -> option != null && !option.isBlank())
                            .map(String::strip).toList();
        }
        if ("TRUE_FALSE".equals(type)) {
            return List.of("TRUE", "FALSE");
        }
        return List.of();
    }

    static List<String> cleanOptions(List<String> options) {
        return options == null ? List.of() : options.stream()
                .filter(option -> option != null && !option.isBlank()).toList();
    }

    static String normaliseType(String type) {
        if (type == null) {
            return null;
        }
        String upper = type.trim().toUpperCase(Locale.ROOT);
        return ALLOWED_TYPES.contains(upper) ? upper : null;
    }

    static String normaliseAnswer(String type, String answer) {
        if ("TRUE_FALSE".equals(type)) {
            return sameText(answer, "FALSE") ? "FALSE" : "TRUE";
        }
        return answer == null ? "" : answer.strip();
    }

    static boolean sameText(String left, String right) {
        return left != null && right != null && left.strip().equalsIgnoreCase(right.strip());
    }
}
