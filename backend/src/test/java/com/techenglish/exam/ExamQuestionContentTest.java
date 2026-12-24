package com.techenglish.exam;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ExamQuestionContentTest {

    @Test
    void dialogueBankChoiceMustComeFromTheSharedBank() {
        ExamApiDtos.DraftItem valid = dialogueDraft("How are you?", List.of("How are you?", "Bye."));
        assertThat(ExamQuestionContent.validate(valid, true)).isEmpty();

        ExamApiDtos.DraftItem invalid = dialogueDraft("Not in the bank", List.of("How are you?", "Bye."));
        assertThat(ExamQuestionContent.validate(invalid, true))
                .anyMatch(issue -> issue.contains("必须是句框中的一项"));
    }

    @Test
    void wordFormRequiresABankAndAcceptsTransformedAnswers() {
        ExamApiDtos.SubQuestion sub = new ExamApiDtos.SubQuestion(
                "1", List.of(), "best", "", BigDecimal.ONE, "FILL");
        ExamApiDtos.DraftItem valid = new ExamApiDtos.DraftItem(
                null, "WORD_FORM", "用所给词的适当形式填空。", List.of(), "", "",
                BigDecimal.ONE, List.of(), "She is the ___1___ student.", List.of(sub),
                List.of("good", "care"));
        assertThat(ExamQuestionContent.validate(valid, true)).isEmpty();

        ExamApiDtos.DraftItem missingBank = new ExamApiDtos.DraftItem(
                null, "WORD_FORM", "用所给词的适当形式填空。", List.of(), "", "",
                BigDecimal.ONE, List.of(), "She is the ___1___ student.", List.of(sub), List.of());
        assertThat(ExamQuestionContent.validate(missingBank, true))
                .anyMatch(issue -> issue.contains("缺少方框中的单词"));
    }

    @Test
    void readingAllowsMixedModesIncludingOpenSentenceAnswers() {
        ExamApiDtos.SubQuestion choice = new ExamApiDtos.SubQuestion(
                "Q1", List.of("a", "b"), "a", "", BigDecimal.ONE, "CHOICE");
        ExamApiDtos.SubQuestion open = new ExamApiDtos.SubQuestion(
                "Why?", List.of(), "Because it is useful.", "", BigDecimal.ONE, "OPEN");
        ExamApiDtos.DraftItem item = new ExamApiDtos.DraftItem(
                null, "READING", "阅读短文，回答问题。", List.of(), "", "",
                new BigDecimal("2"), List.of(), "Passage text.", List.of(choice, open), List.of());
        assertThat(ExamQuestionContent.validate(item, true)).isEmpty();

        ExamApiDtos.DraftItem openWithOptions = new ExamApiDtos.DraftItem(
                null, "READING", "阅读短文，回答问题。", List.of(), "", "",
                BigDecimal.ONE, List.of(), "Passage text.",
                List.of(new ExamApiDtos.SubQuestion(
                        "Why?", List.of("a", "b"), "Because.", "", BigDecimal.ONE, "OPEN")),
                List.of());
        assertThat(ExamQuestionContent.validate(openWithOptions, true))
                .anyMatch(issue -> issue.contains("不应有选项"));
    }

    @Test
    void legacyCompositeWithoutAnswerModeStillValidatesByShape() {
        ExamApiDtos.SubQuestion legacyChoice = new ExamApiDtos.SubQuestion(
                "41", List.of("when", "that"), "when", "", BigDecimal.ONE);
        ExamApiDtos.SubQuestion legacyFill = new ExamApiDtos.SubQuestion(
                "42", List.of(), "arrived", "", BigDecimal.ONE);
        ExamApiDtos.DraftItem item = new ExamApiDtos.DraftItem(
                null, "CLOZE", "完形填空", List.of(), "", "",
                new BigDecimal("2"), List.of(), "Passage.", List.of(legacyChoice, legacyFill));
        assertThat(ExamQuestionContent.validate(item, true)).isEmpty();
    }

    private static ExamApiDtos.DraftItem dialogueDraft(String answer, List<String> bank) {
        ExamApiDtos.SubQuestion sub = new ExamApiDtos.SubQuestion(
                "1", List.of(), answer, "", BigDecimal.ONE, "BANK_CHOICE");
        return new ExamApiDtos.DraftItem(
                null, "DIALOGUE", "从方框中选择合适的句子补全对话。", List.of(), "", "",
                BigDecimal.ONE, List.of(), "A: ___1___\nB: Fine.", List.of(sub), bank);
    }
}
