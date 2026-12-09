package com.techenglish.wordform;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** Request/response shapes for the word-form drill API. */
public final class WordFormDtos {

    private WordFormDtos() {
    }

    // ---- Overview ---------------------------------------------------------

    public record OverviewResponse(
            int totalItems,
            int answeredCount,
            int correctCount,
            int accuracy,
            int mistakeCount,
            int todayAnswered,
            Integer level,
            List<LevelDto> levels,
            List<CategoryDto> categories,
            UnfinishedSessionDto unfinished,
            List<SessionSummaryDto> recentSessions) {
    }

    public record LevelDto(int value, String label, int itemCount) {
    }

    public record CategoryDto(
            String code,
            String label,
            String group,
            String description,
            int itemCount,
            int answeredCount,
            int correctCount,
            int accuracy,
            int mistakeCount) {
    }

    public record UnfinishedSessionDto(
            Long id,
            String mode,
            String modeLabel,
            String category,
            String categoryLabel,
            int answeredCount,
            int totalQuestions) {
    }

    public record SessionSummaryDto(
            Long id,
            String mode,
            String modeLabel,
            String category,
            String categoryLabel,
            int totalQuestions,
            int correctCount,
            int percent,
            Instant createdAt) {
    }

    // ---- Start / detail ---------------------------------------------------

    public record StartRequest(
            @NotBlank @Size(max = 20) String mode,
            @Size(max = 30) String category,
            Integer level,
            Integer count) {
    }

    public record StartResponse(Long sessionId, int totalQuestions) {
    }

    public record SessionDetail(
            Long id,
            String mode,
            String modeLabel,
            String category,
            String categoryLabel,
            Integer level,
            String levelLabel,
            int totalQuestions,
            int answeredCount,
            int correctCount,
            boolean finished,
            Instant createdAt,
            List<QuestionView> questions) {
    }

    public record QuestionView(
            Long itemId,
            String category,
            String categoryLabel,
            int level,
            String levelLabel,
            String prompt,
            String hint,
            List<String> options,
            boolean answered,
            String yourAnswer,
            Boolean correct,
            String correctAnswer,
            String explanation,
            String example) {
    }

    // ---- Answer / finish --------------------------------------------------

    public record AnswerRequest(
            @NotNull Long itemId,
            @Size(max = 120) String answer) {
    }

    public record AnswerResponse(
            Long itemId,
            boolean correct,
            String correctAnswer,
            String explanation,
            String example,
            int answeredCount,
            int correctCount) {
    }

    public record SessionResult(
            Long sessionId,
            String mode,
            String modeLabel,
            String category,
            String categoryLabel,
            Integer level,
            String levelLabel,
            int totalQuestions,
            int answeredCount,
            int correctCount,
            int percent,
            long durationSeconds,
            List<CategoryResultDto> byCategory,
            List<ResultItemDto> results) {
    }

    public record CategoryResultDto(String category, String label, int total, int correct) {
    }

    public record ResultItemDto(
            Long itemId,
            String category,
            String categoryLabel,
            String prompt,
            String hint,
            List<String> options,
            String yourAnswer,
            String correctAnswer,
            boolean correct,
            String explanation,
            String example) {
    }
}
