package com.techenglish.app.core.ai

import com.techenglish.app.core.network.QuickPracticeQuestion
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import java.util.Locale

/** 速练 AI 输出解析或校验失败（message 可直接用于界面提示）。 */
class QuickPracticeException(message: String) : Exception(message)

/**
 * 解析并校验 App 直连模型返回的速练 JSON。
 * 服务端保存前还会再校验一次；这里先挡住明显残缺/超量/答案不在选项中的结果，
 * 以便自动重试或给出明确提示。
 */
object QuickPracticeParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Serializable
    private data class Envelope(val items: List<QuickPracticeQuestion> = emptyList())

    fun parse(raw: String): List<QuickPracticeQuestion> {
        val cleaned = raw.trim().removeCodeFence()
        if (cleaned.isBlank()) {
            throw QuickPracticeException("AI 没有返回题目内容，请重试")
        }
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        val candidate = if (start >= 0 && end > start) {
            cleaned.substring(start, end + 1)
        } else {
            cleaned
        }
        val element = runCatching { json.parseToJsonElement(candidate) }.getOrElse {
            throw QuickPracticeException("AI 返回的题目不是有效 JSON，请重试")
        }
        val items = runCatching {
            when (element) {
                is JsonObject -> json.decodeFromJsonElement<Envelope>(element).items
                is JsonArray -> json.decodeFromJsonElement<List<QuickPracticeQuestion>>(element)
                else -> throw QuickPracticeException("AI 返回的题目格式不正确，请重试")
            }
        }.getOrElse { error ->
            if (error is QuickPracticeException) throw error
            throw QuickPracticeException("AI 返回的题目格式不正确，请重试")
        }
        if (items.isEmpty()) {
            throw QuickPracticeException("AI 没有生成有效题目，请重试")
        }
        return items
    }

    fun validate(
        items: List<QuickPracticeQuestion>,
        expectedCount: Int,
        expectedMcq: Int,
        expectedTrueFalse: Int,
    ): List<QuickPracticeQuestion> {
        if (items.size != expectedCount) {
            throw QuickPracticeException("AI 返回了 ${items.size} 道题，要求 $expectedCount 道，请重试")
        }
        val out = ArrayList<QuickPracticeQuestion>(items.size)
        val seen = HashSet<String>()
        var mcq = 0
        var trueFalse = 0
        items.forEachIndexed { position, item ->
            val number = position + 1
            val type = item.type.trim().uppercase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_')
            val prompt = item.prompt.trim()
            val explanation = item.explanation.trim()
            val subPoint = item.subPoint.trim()
            if (prompt.isEmpty() || prompt.length > 2000) {
                throw QuickPracticeException("第 $number 题题干为空或过长，请重试")
            }
            if (explanation.isEmpty() || explanation.length > 600) {
                throw QuickPracticeException("第 $number 题缺少解析或解析过长，请重试")
            }
            if (subPoint.isEmpty()) {
                throw QuickPracticeException("第 $number 题缺少知识点标签，请重试")
            }
            val key = normalize(prompt)
            if (!seen.add(key)) {
                throw QuickPracticeException("第 $number 题与前面的题目重复，请重试")
            }
            when (type) {
                "MCQ" -> {
                    val options = item.options.map { it.trim() }
                    if (options.size != 4 || options.any { it.isEmpty() }
                        || options.map(::normalize).distinct().size != 4
                    ) {
                        throw QuickPracticeException("第 $number 题的选择题需要 4 个不同选项，请重试")
                    }
                    val answer = canonicalAnswer(item.answer, options)
                        ?: throw QuickPracticeException("第 $number 题的答案不在选项中，请重试")
                    mcq++
                    out.add(QuickPracticeQuestion("MCQ", prompt, options, answer, explanation, subPoint))
                }
                "TRUE_FALSE" -> {
                    val answer = normalizeTrueFalse(item.answer)
                        ?: throw QuickPracticeException("第 $number 题的判断题答案无效，请重试")
                    trueFalse++
                    out.add(QuickPracticeQuestion(
                        "TRUE_FALSE", prompt, listOf("TRUE", "FALSE"), answer, explanation, subPoint,
                    ))
                }
                else -> throw QuickPracticeException("第 $number 题题型不支持，只能生成选择题或判断题")
            }
        }
        if (mcq != expectedMcq || trueFalse != expectedTrueFalse) {
            throw QuickPracticeException(
                "AI 出题配比不符合要求（应 $expectedMcq 道选择 + $expectedTrueFalse 道判断），请重试",
            )
        }
        return out
    }

    private fun canonicalAnswer(raw: String, options: List<String>): String? {
        val answer = raw.trim()
        if (answer.length == 1) {
            val index = "ABCD".indexOf(answer.uppercase(Locale.ROOT))
            if (index >= 0) return options.getOrNull(index)
        }
        return options.firstOrNull { normalize(it) == normalize(answer) }
    }

    private fun normalizeTrueFalse(raw: String): String? =
        when (raw.trim().uppercase(Locale.ROOT)) {
            "TRUE", "T", "YES", "正确", "对" -> "TRUE"
            "FALSE", "F", "NO", "错误", "错" -> "FALSE"
            else -> null
        }

    private fun normalize(value: String): String =
        value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    private fun String.removeCodeFence(): String {
        val trimmed = trim()
        if (!trimmed.startsWith("```")) return trimmed
        val lines = trimmed.lines().toMutableList()
        if (lines.isNotEmpty() && lines.first().trim().startsWith("```")) {
            lines.removeAt(0)
        }
        if (lines.isNotEmpty() && lines.last().trim() == "```") {
            lines.removeAt(lines.lastIndex)
        }
        return lines.joinToString("\n").trim()
    }
}
