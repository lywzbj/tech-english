package com.techenglish.app.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Wire DTOs，字段名与后端 /api/v1 契约一致（Jackson non_null：null 字段不出现在 JSON）。
 * Instant 序列化为 ISO-8601 字符串，BigDecimal 由 kotlinx 走字符串/数字兼容模式。
 */
@Serializable
data class UserDto(
    val id: Long,
    val email: String,
    val displayName: String?,
)

@Serializable
data class ProfileDto(
    val targetBand: Double? = null,
    val examDate: String? = null,
    val dailyMinutes: Int = 75,
    val cefrLevel: String? = null,
    val techStack: List<String> = emptyList(),
    val interests: List<String> = emptyList(),
    val explanationLanguage: String = "zh-CN",
    val onboardingCompleted: Boolean = false,
)

@Serializable
data class AuthResponse(
    val accessToken: String,
    val expiresInSeconds: Long,
    val user: UserDto,
    val profile: ProfileDto,
)

@Serializable
data class MeResponse(val user: UserDto, val profile: ProfileDto)

@Serializable
data class SetupStatusResponse(val needsSetup: Boolean)

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class SetupRequest(
    val email: String,
    val password: String,
    val displayName: String? = null,
)

/** POST /auth/logout 无响应体（204）。 */

// ---- sync DTOs（backend/com/techenglish/sync/SyncDtos.java 镜像） ----

@Serializable
data class YoudaoDbInfo(
    val version: String,
    val size: Long,
    val available: Boolean,
)

@Serializable
data class StatusResponse(
    val serverTime: String,
    val dataVersion: String? = null,
    val youdaoDb: YoudaoDbInfo? = null,
)

@Serializable
data class ConceptNodeRow(
    val id: Long,
    val parentId: Long? = null,
    val nodeType: String,
    val name: String,
    val summary: String? = null,
    val contentMd: String? = null,
    val path: String? = null,
    val depth: Int = 0,
    val sortOrder: Int = 0,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

@Serializable
data class PaperRow(
    val id: Long,
    val name: String,
    val tag: String,
    val durationMinutes: Int,
    val totalScore: Double,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

@Serializable
data class PaperQuestionRow(
    val id: Long,
    val examPaperId: Long,
    val questionId: Long,
    val score: Double,
    val sortOrder: Int = 0,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

@Serializable
data class QuestionRow(
    val id: Long,
    val questionKey: String,
    val domain: String,
    val type: String,
    val prompt: String,
    val optionsJson: String? = null,
    val answer: String? = null,
    val explanation: String? = null,
    val material: String? = null,
    val subQuestionsJson: String? = null,
    val wordBankJson: String? = null,
    val sortOrder: Int? = null,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

@Serializable
data class WordTagRow(
    val id: Long,
    val name: String,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

@Serializable
data class WordTagLinkRow(
    val id: Long,
    val wordId: Long,
    val wordHead: String,
    val tagId: Long,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

/** dictionary_word 行（服务端全局单词缓存，双向同步）。 */
@Serializable
data class DictionaryWordRow(
    val id: Long? = null,
    val entryId: Long? = null,
    val word: String = "",
    val wordLower: String? = null,
    val dictionaryType: String? = null,
    val definitionSource: String? = null,
    val language: String? = null,
    val direction: String? = null,
    val phoneticUk: String? = null,
    val phoneticUs: String? = null,
    val phoneticsJson: String? = null,
    val sensesJson: String? = null,
    val examTypesJson: String? = null,
    val wordFormsJson: String? = null,
    val phrasesJson: String? = null,
    val synonymsJson: String? = null,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

// ---- vocabulary DTOs（backend/com/techenglish/vocabulary/VocabularyDtos.java 镜像） ----

@Serializable
data class VocabCardDto(
    val userVocabId: Long = 0,
    val vocabId: Long = 0,
    val lemma: String = "",
    val pos: String? = null,
    val phonetic: String? = null,
    val definitionEn: String? = null,
    val definitionZh: String? = null,
    val exampleEn: String? = null,
    val exampleZh: String? = null,
    val contextSentence: String? = null,
    val status: String = "NEW",
    val intervalDays: Int = 0,
    val nextReviewAt: String? = null,
)

@Serializable
data class VocabDueResponse(
    val dueCount: Int = 0,
    val cards: List<VocabCardDto> = emptyList(),
)

@Serializable
data class VocabListResponse(
    val total: Int = 0,
    val dueCount: Int = 0,
    val words: List<VocabCardDto> = emptyList(),
)

@Serializable
data class VocabAddRequest(
    val lemma: String,
    val contextSentence: String? = null,
    val definitionZh: String? = null,
    val definitionEn: String? = null,
    val pos: String? = null,
    val origin: String? = null,
    val sourceDoc: String? = null,
)

@Serializable
data class VocabBatchAddRequest(val items: List<VocabAddRequest>)

@Serializable
data class VocabBatchItemResult(
    val lemma: String = "",
    val userVocabId: Long? = null,
    val vocabId: Long? = null,
    val alreadyInDeck: Boolean = false,
    val status: String? = null,
    val intervalDays: Int = 0,
)

@Serializable
data class VocabBatchAddResponse(
    val total: Int = 0,
    val added: Int = 0,
    val alreadyInDeck: Int = 0,
    val results: List<VocabBatchItemResult> = emptyList(),
)

@Serializable
data class VocabReviewRequest(val rating: Int)

@Serializable
data class VocabReviewResponse(
    val userVocabId: Long = 0,
    val nextReviewAt: String? = null,
    val intervalDays: Int = 0,
    val status: String = "",
    val remainingDue: Long = 0,
)

@Serializable
data class DictSenseDto(
    val index: Int = 0,
    val text: String = "",
)

@Serializable
data class DictWordFormDto(
    val name: String = "",
    val value: String = "",
)

@Serializable
data class DictPhraseDto(
    val phrase: String = "",
    val translations: List<String> = emptyList(),
)

@Serializable
data class DictSynonymDto(
    val pos: String = "",
    val translation: String = "",
    val words: List<String> = emptyList(),
)

@Serializable
data class VocabLookupResponse(
    val vocabId: Long? = null,
    val lemma: String = "",
    val pos: String? = null,
    val phonetic: String? = null,
    val definitionEn: String? = null,
    val definitionZh: String? = null,
    val senses: List<DictSenseDto> = emptyList(),
    val exampleEn: String? = null,
    val exampleZh: String? = null,
    val category: String? = null,
    val domain: String? = null,
    val inDeck: Boolean = false,
    val provider: String? = null,
    val examTypes: List<String> = emptyList(),
    val wordForms: List<DictWordFormDto> = emptyList(),
    val phrases: List<DictPhraseDto> = emptyList(),
    val synonyms: List<DictSynonymDto> = emptyList(),
)

@Serializable
data class PushWordsRequest(val words: List<DictionaryWordRow>)

@Serializable
data class PushWordsResponse(
    val received: Int = 0,
    val inserted: Int = 0,
    val words: List<DictionaryWordRow> = emptyList(),
)

@Serializable
data class AttemptRow(
    val id: Long,
    val examPaperId: Long,
    val status: String,
    val mode: String = "EXAM",
    val startedAt: String,
    val submittedAt: String? = null,
    val elapsedSeconds: Int? = null,
    val overtime: Int = 0,
    val score: Double? = null,
    val totalScore: Double = 0.0,
    val updatedAt: String? = null,
    val deleted: Int = 0,
    val progress: PracticeProgressDto? = null,
)

@Serializable
data class PracticeProgressDto(
    val answers: List<AnswerItem> = emptyList(),
    val lastQuestionIndex: Int = 0,
)

@Serializable
data class AttemptQuestionRow(
    val id: Long,
    val attemptId: Long,
    val questionId: Long,
    val questionKey: String,
    val answer: String? = null,
    val maxScore: Double = 0.0,
    val score: Double = 0.0,
    val correct: Boolean? = null,
    val judgedBy: String? = null,
    val feedback: String? = null,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

@Serializable
data class PullResponse(
    val serverTime: String,
    val full: Boolean = false,
    val profile: ProfileDto? = null,
    val conceptNodes: List<ConceptNodeRow> = emptyList(),
    val papers: List<PaperRow> = emptyList(),
    val paperQuestions: List<PaperQuestionRow> = emptyList(),
    val questions: List<QuestionRow> = emptyList(),
    val wordTags: List<WordTagRow> = emptyList(),
    val wordTagLinks: List<WordTagLinkRow> = emptyList(),
    val dictionaryWords: List<DictionaryWordRow> = emptyList(),
    val attempts: List<AttemptRow> = emptyList(),
    val attemptQuestions: List<AttemptQuestionRow> = emptyList(),
    val readingTags: List<ReadingTagRow> = emptyList(),
    val readingArticles: List<ReadingArticleRow> = emptyList(),
    val readingQuestions: List<ReadingQuestionRow> = emptyList(),
    val readingNotes: List<ReadingNoteRow> = emptyList(),
    val readingProgress: List<ReadingProgressRow> = emptyList(),
    val readingSessions: List<ReadingSessionRow> = emptyList(),
)

@Serializable
data class AnswerItem(
    val questionId: Long,
    val answer: String? = null,
    val skipped: Boolean = false,
)

@Serializable
data class PushAttemptRequest(
    val paperId: Long,
    val elapsedSeconds: Int? = null,
    val answers: List<AnswerItem> = emptyList(),
    val mode: String = "EXAM",
)

@Serializable
data class PushPracticeRequest(
    val paperId: Long,
    val answers: List<AnswerItem> = emptyList(),
    val lastQuestionIndex: Int = 0,
)

@Serializable
data class PushPracticeResponse(
    val attemptId: Long = 0,
    val paperId: Long = 0,
    val updatedAt: String? = null,
    val progress: PracticeProgressDto? = null,
)

@Serializable
data class PushAttemptResponse(
    val attemptId: Long,
    val paperId: Long,
    val paperName: String,
    val tagLabel: String,
    val status: String,
    val score: Double,
    val totalScore: Double,
    val overtime: Boolean = false,
    val elapsedSeconds: Int? = null,
    val submittedAt: String? = null,
)

/** 后端错误体 {timestamp,status,code,message}。 */
@Serializable
data class ApiError(
    val timestamp: String? = null,
    val status: Int? = null,
    val code: String? = null,
    val message: String? = null,
)

// ---- reading lab sync DTOs（backend/com/techenglish/sync/SyncDtos.java 镜像） ----

@Serializable
data class ReadingTagRow(
    val id: Long,
    val name: String,
    val sourceType: String? = null,
    val sortOrder: Int = 0,
    val enabled: Boolean = true,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

@Serializable
data class ReadingArticleRow(
    val id: Long,
    val title: String,
    val subtitle: String? = null,
    val sourceType: String? = null,
    val tagId: Long? = null,
    val sourceUrl: String? = null,
    val summary: String? = null,
    val contentMd: String = "",
    val wordCount: Int = 0,
    val cefrLevel: String = "",
    val topicsJson: String? = null,
    val estimatedMinutes: Int = 0,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

@Serializable
data class ReadingQuestionRow(
    val id: Long,
    val articleId: Long,
    val type: String = "",
    val prompt: String = "",
    val optionsJson: String? = null,
    val answer: String = "",
    val explanation: String? = null,
    val sortOrder: Int = 0,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

@Serializable
data class ReadingNoteRow(
    val id: Long,
    val articleId: Long,
    val noteType: String = "SENTENCE",
    val selectedText: String = "",
    val contextText: String? = null,
    val headingId: String? = null,
    val headingText: String? = null,
    val memo: String? = null,
    val aiJson: String? = null,
    val promptVersion: String? = null,
    val provider: String? = null,
    val model: String? = null,
    val grammarTopicId: Long? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

@Serializable
data class ReadingProgressRow(
    val articleId: Long,
    val scrollPercent: Int = 0,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

@Serializable
data class ReadingSessionRow(
    val id: Long,
    val articleId: Long,
    val startedAt: String? = null,
    val finishedAt: String? = null,
    val minutes: Int = 0,
    val questionsCorrect: Int = 0,
    val questionsTotal: Int = 0,
    val updatedAt: String? = null,
    val deleted: Int = 0,
)

@Serializable
data class ReadingNotePushRow(
    val localId: Long,
    val serverId: Long? = null,
    val articleId: Long,
    val noteType: String,
    val selectedText: String,
    val contextText: String? = null,
    val headingId: String? = null,
    val headingText: String? = null,
    val memo: String? = null,
    val deleted: Int = 0,
)

@Serializable
data class PushReadingNotesRequest(val notes: List<ReadingNotePushRow>)

@Serializable
data class ReadingNotePushResult(
    val localId: Long,
    val removed: Boolean = false,
    val note: ReadingNoteRow? = null,
)

@Serializable
data class PushReadingNotesResponse(val results: List<ReadingNotePushResult> = emptyList())

@Serializable
data class ReadingProgressPushRow(val articleId: Long, val scrollPercent: Int)

@Serializable
data class PushReadingProgressRequest(val progress: List<ReadingProgressPushRow>)

@Serializable
data class PushReadingProgressResponse(val progress: List<ReadingProgressRow> = emptyList())

@Serializable
data class ReadingAnswerItem(val questionId: Long, val answer: String = "")

@Serializable
data class PushReadingSessionRequest(
    val localId: Long,
    val articleId: Long,
    val minutes: Int,
    val answers: List<ReadingAnswerItem> = emptyList(),
)

@Serializable
data class PushReadingSessionsRequest(val sessions: List<PushReadingSessionRequest>)

@Serializable
data class PushReadingSessionResult(
    val localId: Long,
    val session: ReadingSessionRow? = null,
    val total: Int = 0,
    val correct: Int = 0,
    val score: Double = 0.0,
    val message: String = "",
)

@Serializable
data class PushReadingSessionsResponse(val results: List<PushReadingSessionResult> = emptyList())

