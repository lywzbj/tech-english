package com.techenglish.app.feature.reading

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 服务端 persisted reading_note.ai_json 里的一条短语/搭配/语法点。 */
data class ReadingAiPart(
    val name: String,
    val explanation: String? = null,
    val example: String? = null,
    val cefrLevel: String? = null,
)

/** 易错点：错误写法 → 正确写法 → 原因。 */
data class ReadingAiMistake(
    val wrong: String? = null,
    val right: String,
    val explanation: String? = null,
)

/** 阅读笔记 AI 解析（与网页 ReadingNotesPanel 展示字段一致）。 */
data class ReadingNoteAi(
    val translation: String? = null,
    val meaning: String? = null,
    val structure: String? = null,
    val grammarPoint: String? = null,
    val grammarSummary: String? = null,
    val grammarLevel: String? = null,
    val grammarExplanation: String? = null,
    val grammarPoints: List<ReadingAiPart> = emptyList(),
    val commonMistakes: List<ReadingAiMistake> = emptyList(),
    val collocations: List<ReadingAiPart> = emptyList(),
    val phrases: List<ReadingAiPart> = emptyList(),
) {
    val isEmpty: Boolean
        get() = translation.isNullOrBlank() && meaning.isNullOrBlank() &&
            structure.isNullOrBlank() && grammarPoint.isNullOrBlank() &&
            grammarPoints.isEmpty() && commonMistakes.isEmpty() &&
            collocations.isEmpty() && phrases.isEmpty()
}

private val readingAiJson = Json { ignoreUnknownKeys = true }

fun parseReadingNoteAi(raw: String?): ReadingNoteAi? {
    if (raw.isNullOrBlank()) return null
    val obj = runCatching {
        readingAiJson.parseToJsonElement(raw) as? JsonObject
    }.getOrNull() ?: return null

    val grammar = obj["grammar"] as? JsonObject
    val ai = ReadingNoteAi(
        translation = obj.string("translation"),
        meaning = obj.string("meaning"),
        structure = obj.string("structure"),
        grammarPoint = grammar?.string("point"),
        grammarSummary = grammar?.string("summary"),
        grammarLevel = grammar?.string("cefrLevel"),
        grammarExplanation = grammar?.string("explanation"),
        grammarPoints = obj.parts("grammarPoints"),
        commonMistakes = obj.mistakes("commonMistakes"),
        collocations = obj.parts("collocations"),
        phrases = obj.parts("phrases"),
    )
    return ai.takeUnless { it.isEmpty }
}

private fun JsonObject.string(key: String): String? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    val text = runCatching { primitive.content }.getOrNull()?.trim()
    return text?.takeIf { it.isNotEmpty() }
}

private fun JsonObject.parts(key: String): List<ReadingAiPart> {
    val array = this[key] as? JsonArray ?: return emptyList()
    return array.mapNotNull { element ->
        val part = element as? JsonObject ?: return@mapNotNull null
        val name = part.string("name") ?: return@mapNotNull null
        ReadingAiPart(
            name = name,
            explanation = part.string("explanation"),
            example = part.string("example"),
            cefrLevel = part.string("cefrLevel"),
        )
    }
}

private fun JsonObject.mistakes(key: String): List<ReadingAiMistake> {
    val array = this[key] as? JsonArray ?: return emptyList()
    return array.mapNotNull { element ->
        val mistake = element as? JsonObject ?: return@mapNotNull null
        val right = mistake.string("right") ?: return@mapNotNull null
        ReadingAiMistake(
            wrong = mistake.string("wrong"),
            right = right,
            explanation = mistake.string("explanation"),
        )
    }
}
