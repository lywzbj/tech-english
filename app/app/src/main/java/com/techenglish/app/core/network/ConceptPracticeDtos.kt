package com.techenglish.app.core.network

import kotlinx.serialization.Serializable

/** 概念随堂速练接口 DTO，字段对应后端 ConceptExerciseDtos。 */

@Serializable
data class ConceptExerciseSetupResponse(
    val nodeId: Long,
    val conceptName: String = "",
    val summary: String? = null,
    val cefrLevel: String? = null,
    val recommendedDifficulty: String = "BEGINNER",
    val aiConfigured: Boolean = false,
    val sets: List<ConceptExerciseSetSummary> = emptyList(),
)

@Serializable
data class ConceptExerciseSetSummary(
    val id: Long,
    val mode: String = "FULL",
    val difficulty: String = "",
    val difficultyLabel: String = "",
    val totalQuestions: Int = 0,
    val maxScore: Int = 0,
    val attemptCount: Int = 0,
    val historyCount: Int = 0,
    val bestScore: Int? = null,
    val createdAt: String? = null,
    val lastAttemptAt: String? = null,
)

@Serializable
data class ConceptExerciseSetDetail(
    val id: Long,
    val mode: String = "FULL",
    val conceptNodeId: Long,
    val conceptName: String = "",
    val difficulty: String = "",
    val difficultyLabel: String = "",
    val totalQuestions: Int = 0,
    val maxScore: Int = 0,
    val createdAt: String? = null,
    val questions: List<ConceptExerciseQuestion> = emptyList(),
)

@Serializable
data class ConceptExerciseQuestion(
    val index: Int,
    val type: String,
    val prompt: String,
    val options: List<String> = emptyList(),
    val material: String? = null,
    val subQuestions: List<ConceptExerciseSubQuestion> = emptyList(),
)

@Serializable
data class ConceptExerciseSubQuestion(
    val stem: String = "",
    val options: List<String> = emptyList(),
)

@Serializable
data class QuickPracticePrepareRequest(val questionCount: Int)

@Serializable
data class QuickPracticePrepareResponse(
    val nodeId: Long,
    val conceptName: String = "",
    val questionCount: Int,
    val difficulty: String = "",
    val difficultyLabel: String = "",
    val promptVersion: String,
    val maxOutputTokens: Int = 3000,
    val timeoutSeconds: Int = 180,
    val mcqCount: Int = 0,
    val trueFalseCount: Int = 0,
    val systemPrompt: String,
    val userPrompt: String,
) {
    override fun toString(): String =
        "QuickPracticePrepareResponse(nodeId=$nodeId, questionCount=$questionCount, " +
            "promptVersion=$promptVersion)"
}

@Serializable
data class QuickPracticeQuestion(
    val type: String,
    val prompt: String,
    val options: List<String> = emptyList(),
    val answer: String,
    val explanation: String,
    val subPoint: String = "",
)

@Serializable
data class QuickPracticeSaveRequest(
    val questionCount: Int,
    val promptVersion: String,
    val questions: List<QuickPracticeQuestion>,
)

@Serializable
data class ConceptAnswerItem(
    val index: Int,
    val answer: String = "",
)

@Serializable
data class ConceptSubmitRequest(val answers: List<ConceptAnswerItem>)

@Serializable
data class ConceptSubmitResponse(
    val score: Int = 0,
    val maxScore: Int = 0,
    val percent: Int = 0,
    val correctQuestions: Int = 0,
    val totalQuestions: Int = 0,
    val warning: String? = null,
    val submittedAt: String? = null,
    val results: List<ConceptResultItem> = emptyList(),
)

@Serializable
data class ConceptResultItem(
    val index: Int,
    val type: String,
    val prompt: String,
    val options: List<String> = emptyList(),
    val yourAnswer: String? = null,
    val correctAnswer: String? = null,
    val correct: Boolean = false,
    val score: Int = 0,
    val maxScore: Int = 0,
    val feedback: String? = null,
    val explanation: String? = null,
    val judgedBy: String? = null,
    val material: String? = null,
    val subResults: List<ConceptSubResult> = emptyList(),
    val subPoint: String? = null,
)

@Serializable
data class ConceptSubResult(
    val stem: String = "",
    val options: List<String> = emptyList(),
    val yourAnswer: String? = null,
    val correctAnswer: String? = null,
    val correct: Boolean = false,
    val score: Int = 0,
    val maxScore: Int = 0,
    val explanation: String? = null,
)
