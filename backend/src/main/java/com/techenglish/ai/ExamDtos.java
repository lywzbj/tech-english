package com.techenglish.ai;

import java.util.List;

/**
 * DTOs for the two exam-paper AI purposes. Mirrors the JSON shapes of
 * {@code prompts/exam-import/v4-*.md} and {@code prompts/exam-grade/v2-*.md}.
 *
 * <p>Import output is a DRAFT: it rides back to the review page unvalidated and
 * unpersisted; {@code ExamImportService} re-checks every item and the learner
 * approves (possibly edited) questions before anything enters the bank.
 */
public final class ExamDtos {

    private ExamDtos() {
    }

    /**
     * One extracted question. {@code type} is normalised by the model to
     * MCQ / TRUE_FALSE / FILL_BLANK / WRITING / CLOZE / READING / DIALOGUE / WORD_FORM;
     * {@code answer} follows the same
     * conventions as the question bank (full option text, TRUE/FALSE,
     * {@code ~}-separated accepted fill-blank answers, or a writing model answer).
     *
     * <p>For the composite types the passage lives in {@code material} and the
     * numbered sub-questions in {@code subQuestions}; {@code options}/{@code answer}
     * stay empty for those.
     */
    public record ExamImportQuestion(
            Integer index,
            String type,
            String prompt,
            List<String> options,
            String answer,
            String explanation,
            Integer suggestedScore,
            String material,
            List<ExamSubQuestion> subQuestions,
            List<String> wordBank
    ) {
    }

    /**
     * One sub-question of a composite item (a cloze blank, dialogue blank or
     * reading question). {@code answerMode} is CHOICE / BANK_CHOICE / FILL / OPEN;
     * null infers the legacy options-or-fill shape. {@code suggestedScore} is on
     * this sub-question's own scale.
     */
    public record ExamSubQuestion(
            String stem,
            List<String> options,
            String answer,
            String explanation,
            Integer suggestedScore,
            String answerMode
    ) {
    }

    /** Spring AI structured-output target for the exam-import purpose. */
    public record ExamImportPayload(List<ExamImportQuestion> questions) {
    }

    /** Validated model output plus provenance, straight from the gateway. */
    public record ExamImportResponse(
            String provider,
            String model,
            String promptVersion,
            List<ExamImportQuestion> questions
    ) {
    }

    /**
     * One score verdict for a subjective exam item. {@code score} is on the
     * item's own 0..maxScore scale (halves allowed), {@code index} echoes the
     * submitted position so verdicts survive out-of-order replies.
     */
    public record ExamGradeVerdict(Integer index, Double score, String comment) {
    }

    /** Spring AI structured-output target for the exam-grade purpose. */
    public record ExamGradePayload(List<ExamGradeVerdict> verdicts) {
    }
}
