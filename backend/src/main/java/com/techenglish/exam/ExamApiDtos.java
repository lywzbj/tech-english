package com.techenglish.exam;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Wire DTOs for the exam-paper module. Question answers, explanations and
 * option notes never leave the server before grading — client-facing question
 * views carry prompt + options + score only.
 */
public final class ExamApiDtos {

    private ExamApiDtos() {
    }

    /** One paper row on the list page, with bank size and score history. */
    public record PaperSummary(
            Long id,
            String name,
            String tag,
            String tagLabel,
            Long conceptNodeId,
            String conceptName,
            Integer durationMinutes,
            BigDecimal totalScore,
            int questionCount,
            Instant updatedAt,
            int attemptCount,
            BigDecimal bestScore
    ) {
    }

    /** Paged paper list: {@code page} is zero-based, {@code total} counts all live papers. */
    public record PaperPageResponse(
            List<PaperSummary> items,
            long total,
            int page,
            int size
    ) {
    }

    /** Batch soft-delete body: paper ids owned by the current user. */
    public record BatchDeleteRequest(
            @NotEmpty @Size(max = 200) List<Long> ids
    ) {
    }

    public record BatchDeleteResponse(int deleted) {
    }

    /** Paper plus its (answer-free) question cards and attempt history. */
    public record PaperDetail(
            Long id,
            String name,
            String tag,
            String tagLabel,
            Long conceptNodeId,
            String conceptName,
            Integer durationMinutes,
            BigDecimal totalScore,
            Instant createdAt,
            List<QuestionCard> questions,
            List<AttemptSummary> attempts
    ) {
    }

    /** Question card as shown to the owner (still no answer/explanation). */
    public record QuestionCard(
            Long id,
            String questionKey,
            String type,
            String prompt,
            List<String> options,
            BigDecimal score,
            Integer sortOrder,
            String material,
            List<SubQuestionView> subQuestions,
            List<String> wordBank
    ) {
    }

    /** Sub-question of a composite item as served for display — answers stripped. */
    public record SubQuestionView(
            String stem,
            List<String> options,
            String answerMode
    ) {
    }

    /** Create/update body: name, fixed tag, time limit and optional source concept node. */
    public record PaperRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank String tag,
            @NotNull @Min(1) @Max(480) Integer durationMinutes,
            Long conceptNodeId
    ) {
    }

    /** One historical sitting on the detail page. */
    public record AttemptSummary(
            Long id,
            Instant startedAt,
            Instant submittedAt,
            String status,
            String mode,
            BigDecimal score,
            BigDecimal totalScore,
            boolean overtime,
            int questionCount
    ) {
    }

    /**
     * AI extraction result shown on the review page. Nothing is persisted yet;
     * the learner edits, sets scores and then posts the set back.
     */
    public record ImportDraft(
            String provider,
            String model,
            String promptVersion,
            int textChars,
            int chunks,
            List<DraftItem> questions
    ) {
    }

    public record MarkdownImportRequest(@NotBlank String markdown) {
    }

    /**
     * One header/row/cell problem found while reading the Excel template.
     * Every problem is returned in a single response so the learner can fix
     * the workbook in one pass instead of re-uploading for each error.
     * {@code sheet}, {@code row} (1-based) and {@code column} (Excel letter)
     * locate the problem; sheet-level problems leave row/column null.
     */
    public record ExcelImportError(
            String sheet,
            Integer row,
            String column,
            String message
    ) {
    }

    /** Structured 400 body for an Excel workbook with validation problems. */
    public record ExcelImportFailure(
            String code,
            String message,
            List<ExcelImportError> errors
    ) {
    }

    /**
     * One draft item, or one item on the save request. {@code tempId} is a
     * client-side row id echoed back untouched. {@code warnings} lists
     * validation problems for the review page; on save the server re-checks and
     * rejects hard errors.
     *
     * <p>For composite types (CLOZE / READING / DIALOGUE / WORD_FORM) the passage
     * rides in {@code material}, an optional shared sentence/word box in
     * {@code wordBank}, the numbered sub-questions in {@code subQuestions}, and
     * {@code options}/{@code answer} stay empty — per-type presence rules are
     * enforced in {@code ExamQuestionContent.validate} (not by bean validation)
     * so the review page keeps seeing warnings instead of a flat 400.
     */
    public record DraftItem(
            Integer tempId,
            @NotBlank String type,
            String prompt,
            List<String> options,
            String answer,
            String explanation,
            @NotNull @DecimalMin("0.5") @DecimalMax("100") BigDecimal score,
            List<String> warnings,
            String material,
            List<SubQuestion> subQuestions,
            List<String> wordBank
    ) {
        public DraftItem(Integer tempId, String type, String prompt, List<String> options,
                         String answer, String explanation, BigDecimal score,
                         List<String> warnings, String material,
                         List<SubQuestion> subQuestions) {
            this(tempId, type, prompt, options, answer, explanation, score,
                    warnings, material, subQuestions, null);
        }
    }

    /**
     * One sub-question of a composite draft item; mirrors the stored
     * {@code question.sub_questions_json} shape. {@code answerMode} is
     * CHOICE / BANK_CHOICE / FILL / OPEN; null on legacy data infers the old
     * options-or-fill shape.
     */
    public record SubQuestion(
            String stem,
            List<String> options,
            String answer,
            String explanation,
            BigDecimal score,
            String answerMode
    ) {
        public SubQuestion(String stem, List<String> options, String answer,
                           String explanation, BigDecimal score) {
            this(stem, options, answer, explanation, score, null);
        }
    }

    public record SaveQuestionsRequest(
            @Valid @NotEmpty List<DraftItem> questions
    ) {
    }

    public record SaveResponse(
            PaperDetail paper,
            int added
    ) {
    }

    /** Full saved-question content for the owner's edit form; never used by practice. */
    public record EditableQuestion(
            Long id,
            String type,
            String prompt,
            List<String> options,
            String answer,
            String explanation,
            BigDecimal score,
            String material,
            List<SubQuestion> subQuestions,
            List<String> wordBank
    ) {
    }

    /** In-place content update; the saved question's type is fixed. */
    public record QuestionUpdateRequest(
            @NotBlank String type,
            String prompt,
            List<String> options,
            String answer,
            String explanation,
            @NotNull @DecimalMin("0.5") @DecimalMax("100") BigDecimal score,
            String material,
            List<SubQuestion> subQuestions,
            List<String> wordBank
    ) {
        public QuestionUpdateRequest(String type, String prompt, List<String> options,
                                     String answer, String explanation, BigDecimal score,
                                     String material, List<SubQuestion> subQuestions) {
            this(type, prompt, options, answer, explanation, score, material,
                    subQuestions, null);
        }
    }

    /** Everything the practice page needs: identity, mode, timing, answer-free paper. */
    public record StartResponse(
            Long attemptId,
            Long paperId,
            String paperName,
            String tagLabel,
            String mode,
            Integer durationMinutes,
            BigDecimal totalScore,
            Instant startedAt,
            Instant deadline,
            boolean resumed,
            List<AnswerItem> savedAnswers,
            int lastQuestionIndex,
            List<ExamQuestionView> questions
    ) {
    }

    /** Practice-mode progress body: all answers so far plus the current question index. */
    public record SaveProgressRequest(
            @NotNull @Valid List<AnswerItem> answers,
            Integer lastQuestionIndex
    ) {
    }

    /** A question as served during a sitting (composite items carry material + answer-free sub-questions). */
    public record ExamQuestionView(
            Long id,
            String type,
            String prompt,
            List<String> options,
            BigDecimal score,
            String material,
            List<SubQuestionView> subQuestions,
            List<String> wordBank
    ) {
    }

    public record SubmitRequest(
            @Valid @NotEmpty List<AnswerItem> answers
    ) {
    }

    /**
     * One answer row. {@code answer} may be blank — an unanswered question is
     * still an answer row. {@code skipped=true} marks a practice question as
     * 「不会做」: the answer is cleared and the question is graded wrong.
     */
    public record AnswerItem(
            @NotNull Long questionId,
            String answer,
            boolean skipped
    ) {
        public AnswerItem(Long questionId, String answer) {
            this(questionId, answer, false);
        }
    }

    /** Grading result: totals plus per-question reveal. Doubles as the body of
     *  the historical attempt detail endpoint. */
    public record SubmitResponse(
            Long attemptId,
            Long paperId,
            String paperName,
            String tagLabel,
            String status,
            String mode,
            BigDecimal score,
            BigDecimal totalScore,
            boolean overtime,
            Integer elapsedSeconds,
            Instant submittedAt,
            List<ResultItem> results
    ) {
    }

    public record ResultItem(
            Long questionId,
            String type,
            String prompt,
            List<String> options,
            String yourAnswer,
            String correctAnswer,
            Boolean correct,
            BigDecimal score,
            BigDecimal maxScore,
            String feedback,
            String explanation,
            String judgedBy,
            String material,
            List<SubResult> subResults,
            List<String> wordBank
    ) {
    }

    /** Per-sub-question grading detail of a composite item. */
    public record SubResult(
            String stem,
            List<String> options,
            String yourAnswer,
            String correctAnswer,
            boolean correct,
            BigDecimal score,
            BigDecimal maxScore,
            String explanation,
            String answerMode,
            String judgedBy,
            String feedback
    ) {
        public SubResult(String stem, List<String> options, String yourAnswer,
                         String correctAnswer, boolean correct, BigDecimal score,
                         BigDecimal maxScore, String explanation) {
            this(stem, options, yourAnswer, correctAnswer, correct, score,
                    maxScore, explanation, null, null, null);
        }
    }

    /** Static tag dictionary for the create/edit dropdown. */
    public record TagDto(String value, String label) {
    }
}
