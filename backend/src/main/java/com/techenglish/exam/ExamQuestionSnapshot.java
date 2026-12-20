package com.techenglish.exam;

import java.math.BigDecimal;
import java.util.List;

/** Immutable question content captured for one sitting. */
public record ExamQuestionSnapshot(
        Long questionId,
        String questionKey,
        String type,
        String prompt,
        List<String> options,
        String answer,
        String explanation,
        String material,
        List<ExamApiDtos.SubQuestion> subQuestions,
        BigDecimal maxScore,
        List<String> wordBank
) {
    public ExamQuestionSnapshot(Long questionId, String questionKey, String type, String prompt,
                                List<String> options, String answer, String explanation,
                                String material, List<ExamApiDtos.SubQuestion> subQuestions,
                                BigDecimal maxScore) {
        this(questionId, questionKey, type, prompt, options, answer, explanation,
                material, subQuestions, maxScore, null);
    }
}
