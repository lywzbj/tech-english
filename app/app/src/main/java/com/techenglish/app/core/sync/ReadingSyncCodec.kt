package com.techenglish.app.core.sync

import com.techenglish.app.core.network.ReadingAnswerItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 本地阅读会话保存的答题快照，同步完成阅读时上传给服务端重判。 */
@Serializable
data class SavedReadingAnswer(
    val questionId: Long,
    val answer: String = "",
)

val ReadingSyncJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

fun encodeReadingAnswers(answers: List<ReadingAnswerItem>): String =
    ReadingSyncJson.encodeToString(answers.map { SavedReadingAnswer(it.questionId, it.answer) })

fun decodeReadingAnswers(json: String?): List<ReadingAnswerItem> = runCatching {
    ReadingSyncJson.decodeFromString<List<SavedReadingAnswer>>(json ?: "[]")
        .map { ReadingAnswerItem(it.questionId, it.answer) }
}.getOrDefault(emptyList())
