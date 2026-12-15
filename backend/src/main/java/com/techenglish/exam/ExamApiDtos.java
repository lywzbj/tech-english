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
            List<SubQuestionView> subQuestions
    ) {
    }

    /** Sub-question of a composite item as served for display — answers stripped. */
    public record SubQuestionView(
            String stem,
            List<String> options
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
     * One draft item, or one item on the save request. {@code tempId} is a
     * client-side row id echoed back untouched. {@code warnings} lists
     * validation problems for the review page; on save the server re-checks and
     * rejects hard errors.
     *
     * <p>For composite types (CLOZE / READING) the passage rides in
     * {@code material}, the numbered sub-questions in {@code subQuestions}, and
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
            List<SubQuestion> subQuestions
    ) {
    }

    /**
     * One sub-question of a composite draft item; mirrors the stored
     * {@code question.sub_questions_json} shape. Empty {@code options} means a
     * typed fill-in whose accepted answers are {@code ~}-joined in
     * {@code answer}.
     */
    public record SubQuestion(
            String stem,
            List<String> options,
            String answer,
            String explanation,
            BigDecimal score
    ) {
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
            List<SubQuestion> subQuestions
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
            List<SubQuestion> subQuestions
    ) {
    }

    /** Everything the practice page needs: identity, timing, answer-free paper. */
    public record StartResponse(
            Long attemptId,
            Long paperId,
            String paperName,
            String tagLabel,
            Integer durationMinutes,
            BigDecimal totalScore,
            Instant startedAt,
            Instant deadline,
            List<ExamQuestionView> questions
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
            List<SubQuestionView> subQuestions
    ) {
    }

    public record SubmitRequest(
            @Valid @NotEmpty List<AnswerItem> answers
    ) {
    }

    /** {@code answer} may be blank — a skipped question is still an answer row. */
    public record AnswerItem(
            @NotNull Long questionId,
            String answer
    ) {
    }

    /** Grading result: totals plus per-question reveal. Doubles as the body of
     *  the historical attempt detail endpoint. */
    public record SubmitResponse(
            Long attemptId,
            Long paperId,
            String paperName,
            String tagLabel,
            String status,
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
            List<SubResult> subResults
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
            String explanation
    ) {
    }

    /** Static tag dictionary for the create/edit dropdown. */
    public record TagDto(String value, String label) {
    }
}
