package com.techenglish.concept.exercise;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/**
 * Wire DTOs for concept-practice papers. Answers, explanations and sub-question
 * answers never leave the server before grading: {@link SetDetail} carries only
 * prompts, options and the shared passage.
 */
public final class ConceptExerciseDtos {

    private ConceptExerciseDtos() {
    }

    /** Difficulty page: concept header, level metadata, AI availability and generated sets. */
    public record SetupResponse(
            Long nodeId,
            String conceptName,
            String summary,
            String cefrLevel,
            String recommendedDifficulty,
            boolean aiConfigured,
            List<LevelDto> levels,
            MemoryPracticeConfig memoryPractice,
            List<SubPointStatDto> subPoints,
            List<SetSummary> sets
    ) {
    }

    /** Slider bounds and exact type split preview for the web recall practice. */
    public record MemoryPracticeConfig(
            int minQuestions,
            int maxQuestions,
            int defaultQuestions,
            List<MemoryMixDto> mixes
    ) {
    }

    public record MemoryMixDto(
            int questionCount,
            int mcqCount,
            int fillBlankCount,
            int produceCount
    ) {
    }

    /** One lecture section with this learner's all-time accuracy on tagged items. */
    public record SubPointStatDto(
            String label,
            int attempts,
            int correct,
            Integer accuracy,
            boolean weak
    ) {
    }

    /** One difficulty card; counts mirror {@link ConceptExerciseDifficulty}. */
    public record LevelDto(
            String code,
            String label,
            String target,
            String cefrHint,
            int totalQuestions,
            int mcqCount,
            int trueFalseCount,
            int produceCount,
            int transformCount,
            int clozeCount,
            int readingCount,
            int clozeBlanks,
            int readingQuestions,
            int maxScore,
            int estimatedMinutes
    ) {
    }

    /** One historical set on the difficulty page. */
    public record SetSummary(
            Long id,
            /** {@code FULL}, {@code QUICK} or {@code MEMORY}. */
            String mode,
            String difficulty,
            String difficultyLabel,
            int totalQuestions,
            int maxScore,
            int attemptCount,
            /** Sittings with a stored review snapshot; older attempts predate this record. */
            int historyCount,
            Integer bestScore,
            Instant createdAt,
            Instant lastAttemptAt,
            /** 未交卷草稿中已作答的题数；没有草稿时为 0。 */
            int draftAnsweredCount,
            /** 未交卷草稿最近一次保存时间；没有草稿时为 null。 */
            Instant draftUpdatedAt
    ) {
    }

    /** Answer-free practice payload; only the owner can read it. */
    public record SetDetail(
            Long id,
            /** {@code FULL}, {@code QUICK} or {@code MEMORY}. */
            String mode,
            Long conceptNodeId,
            String conceptName,
            String difficulty,
            String difficultyLabel,
            int totalQuestions,
            int maxScore,
            Instant createdAt,
            List<QuestionView> questions,
            /** 未交卷作答草稿；没有草稿时为 null。 */
            DraftSnapshot draft
    ) {
    }

    /** Unsubmitted answers saved for later resume; cleared once the learner submits. */
    public record DraftSnapshot(
            List<AnswerItem> answers,
            int lastQuestionIndex,
            Instant updatedAt
    ) {
    }

    public record QuestionView(
            int index,
            String type,
            String prompt,
            List<String> options,
            String material,
            List<SubQuestionView> subQuestions
    ) {
    }

    public record SubQuestionView(String stem, List<String> options) {
    }

    /** Difficulty code, e.g. {@code BEGINNER}. Legacy full-mode request. */
    public record GenerateRequest(@NotBlank @Size(max = 30) String difficulty) {
    }

    /** Web recall practice: question count chosen from the 10..30 slider. */
    public record MemoryGenerateRequest(
            @NotNull @Min(10) @Max(30) Integer questionCount
    ) {
    }

    /** App quick practice: asks the server to build the generation prompt. */
    public record QuickPrepareRequest(
            @NotNull @Min(5) @Max(20) Integer questionCount
    ) {
    }

    /**
     * Prompt plus generation limits for the app to call its configured
     * OpenAI-compatible provider directly. Model connection settings (base URL,
     * model, API key) are embedded in the app at build time and never returned
     * by the server.
     */
    public record QuickPrepareResponse(
            Long nodeId,
            String conceptName,
            int questionCount,
            String difficulty,
            String difficultyLabel,
            String promptVersion,
            int maxOutputTokens,
            int timeoutSeconds,
            int mcqCount,
            int trueFalseCount,
            String systemPrompt,
            String userPrompt
    ) {
        @Override
        public String toString() {
            return "QuickPrepareResponse[nodeId=" + nodeId
                    + ", questionCount=" + questionCount
                    + ", promptVersion=" + promptVersion + "]";
        }
    }

    /**
     * Raw questions parsed by the app from the direct model response. The server
     * still validates every field, type split and answer before saving.
     */
    public record QuickQuestion(
            @NotBlank @Size(max = 30) String type,
            @NotBlank @Size(max = 2000) String prompt,
            @Size(max = 8) List<String> options,
            @NotBlank @Size(max = 2000) String answer,
            @NotBlank @Size(max = 600) String explanation,
            @Size(max = 200) String subPoint
    ) {
    }

    public record QuickSaveRequest(
            @NotNull @Min(5) @Max(20) Integer questionCount,
            @NotBlank @Size(max = 40) String promptVersion,
            @NotNull @Size(min = 5, max = 20) List<@Valid QuickQuestion> questions
    ) {
    }

    /**
     * One answer. {@code index} is the zero-based position in the set; composite
     * answers are JSON arrays of sub-answers encoded as a string, matching the
     * exam module's convention.
     */
    public record AnswerItem(
            @NotNull Integer index,
            @Size(max = 5000) String answer
    ) {
    }

    public record SubmitRequest(
            @NotNull @Size(max = 60) List<@Valid AnswerItem> answers
    ) {
    }

    /** Auto-saved draft body: answers so far plus the current question index. */
    public record SaveDraftRequest(
            @NotNull @Size(max = 60) List<@Valid AnswerItem> answers,
            Integer lastQuestionIndex
    ) {
    }

    public record SaveDraftResponse(
            /** Null when the draft was cleared because no answer is non-blank. */
            Instant savedAt,
            int answeredCount
    ) {
    }

    public record SubmitResponse(
            int score,
            int maxScore,
            int percent,
            int correctQuestions,
            int totalQuestions,
            String warning,
            Instant submittedAt,
            List<ResultItem> results
    ) {
    }

    public record ResultItem(
            int index,
            String type,
            String prompt,
            List<String> options,
            String yourAnswer,
            String correctAnswer,
            boolean correct,
            int score,
            int maxScore,
            String feedback,
            String explanation,
            String judgedBy,
            String material,
            List<SubResult> subResults,
            /** Lecture section this item was generated for; shown only after grading. */
            String subPoint
    ) {
    }

    /** One submitted sitting in the history list. */
    public record AttemptSummary(
            Long id,
            int score,
            int maxScore,
            int percent,
            int correctQuestions,
            int totalQuestions,
            Instant submittedAt
    ) {
    }

    /** All sittings of one generated set, newest first. */
    public record AttemptHistory(
            Long setId,
            Long conceptNodeId,
            String conceptName,
            String difficulty,
            String difficultyLabel,
            int totalQuestions,
            int maxScore,
            List<AttemptSummary> attempts,
            /** 尚未交卷的作答草稿；没有草稿时为 null。 */
            DraftSnapshot draft
    ) {
    }

    /** A stored sitting; {@code result} has the same shape the submit response used. */
    public record AttemptDetail(
            Long attemptId,
            Long setId,
            Long conceptNodeId,
            String conceptName,
            String difficulty,
            String difficultyLabel,
            int totalQuestions,
            int maxScore,
            Instant submittedAt,
            SubmitResponse result
    ) {
    }

    public record SubResult(
            String stem,
            List<String> options,
            String yourAnswer,
            String correctAnswer,
            boolean correct,
            int score,
            int maxScore,
            String explanation
    ) {
    }
}
