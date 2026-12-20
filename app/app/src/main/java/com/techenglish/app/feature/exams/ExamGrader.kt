package com.techenglish.app.feature.exams

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 本地判分器：规则与后端 ExamGradingService 完全一致——
 * - normalize：strip + 空白折叠 + lowercase；
 * - MCQ/TRUE_FALSE：选项全文比对；
 * - FILL_BLANK：`~` 分隔变体；
 * - 复合题（CLOZE/READING）：逐小题判分部分得分，材料块整体无单一答案；
 * - 主观题（WRITING/TRANSFORM/TRANSLATE/PRODUCE）：无法离线判分，标记 pending。
 */
object ExamGrader {

    private val json = Json { encodeDefaults = false }
    private const val ANSWER_SEPARATOR = "~"

    @Serializable
    data class SubQuestion(
        val stem: String = "",
        val options: List<String> = emptyList(),
        val answer: String? = null,
        val explanation: String? = null,
        val score: Double? = null,
    )

    data class Graded(
        val score: Double,
        val maxScore: Double,
        val correct: Boolean?,
        /** RULE=本地规则判分；AI=需要服务器（主观题 pending）。 */
        val judgedBy: String,
        val feedback: String,
        val subResults: List<SubResult> = emptyList(),
        /** 主观题：true 表示等同步后由服务器判。 */
        val pending: Boolean = false,
    )

    data class SubResult(
        val stem: String,
        val yourAnswer: String,
        val correctAnswer: String?,
        val correct: Boolean,
        val score: Double,
        val maxScore: Double,
        val explanation: String?,
    )

    fun isComposite(type: String): Boolean = type == "CLOZE" || type == "READING"

    fun isSubjective(type: String): Boolean =
        type == "WRITING" || type == "TRANSFORM" || type == "TRANSLATE" || type == "PRODUCE"

    fun isChoice(type: String): Boolean = type == "MCQ" || type == "TRUE_FALSE"

    fun parseOptions(optionsJson: String?): List<String> =
        runCatching { json.decodeFromString<List<String>>(optionsJson ?: "[]") }.getOrElse { emptyList() }

    fun parseSubQuestions(subQuestionsJson: String?): List<SubQuestion> =
        runCatching { json.decodeFromString<List<SubQuestion>>(subQuestionsJson ?: "[]") }
            .getOrElse { emptyList() }

    /** 复合题用户答案编码：小题答案数组的 JSON 串；全部未答时存空串（与前端一致）。 */
    fun encodeCompositeAnswers(answers: List<String>): String {
        val cleaned = answers.map { it.ifBlank { "" } }
        return if (cleaned.any { it.isNotBlank() }) json.encodeToString(cleaned) else ""
    }

    fun decodeCompositeAnswers(answer: String?, expected: Int): List<String> {
        val out = MutableList(expected) { "" }
        if (answer.isNullOrBlank()) return out
        val raw = runCatching { json.decodeFromString<List<String>>(answer) }.getOrNull()
        if (raw != null) {
            for (i in 0 until minOf(expected, raw.size)) {
                out[i] = raw[i] ?: ""
            }
            return out
        }
        // 畸形输入：整串当作第一个小题的答案（后端 parseUserAnswers 行为）。
        if (expected > 0) out[0] = answer
        return out
    }

    /** 题目是否已作答或已标记不会做（交卷前校验用）。 */
    fun isResolved(
        type: String,
        subQuestionsJson: String?,
        given: String?,
        skipped: Boolean,
    ): Boolean {
        if (skipped) return true
        if (isComposite(type)) {
            val subs = parseSubQuestions(subQuestionsJson)
            return decodeCompositeAnswers(given, subs.size).any { it.isNotBlank() }
        }
        return !given.isNullOrBlank()
    }

    /** 判一道题；skipped=true 时按练习模式「不会做」按错题/0 分处理。 */
    fun grade(
        type: String,
        optionsJson: String?,
        answer: String?,
        given: String,
        maxScore: Double,
        subQuestionsJson: String? = null,
        skipped: Boolean = false,
    ): Graded {
        val bankAnswer = answer.orEmpty()
        if (isComposite(type)) {
            return gradeComposite(type, subQuestionsJson, if (skipped) "" else given, maxScore)
        }
        if (skipped) {
            return if (isSubjective(type)) {
                Graded(
                    score = 0.0,
                    maxScore = maxScore,
                    correct = false,
                    judgedBy = "AI",
                    feedback = "已标记不会做，本题按 0 分计。",
                    pending = false,
                )
            } else {
                Graded(
                    score = 0.0,
                    maxScore = maxScore,
                    correct = false,
                    judgedBy = "RULE",
                    feedback = "已标记不会做，本题按错题计。",
                    pending = false,
                )
            }
        }
        if (isSubjective(type)) {
            return Graded(
                score = 0.0,
                maxScore = maxScore,
                correct = null,
                judgedBy = "AI",
                feedback = if (given.isBlank()) "未作答，本题按 0 分计。"
                else "主观题将在联网同步后由 AI 判分。",
                pending = given.isNotBlank(),
            )
        }
        val correct = gradeObjective(type, bankAnswer, given)
        return Graded(
            score = if (correct) maxScore else 0.0,
            maxScore = maxScore,
            correct = correct,
            judgedBy = "RULE",
            feedback = if (correct) "回答正确。" else "回答错误，见解析。",
        )
    }

    private fun gradeComposite(type: String, subQuestionsJson: String?, given: String, maxScore: Double): Graded {
        val subs = parseSubQuestions(subQuestionsJson)
        if (subs.isEmpty()) {
            return Graded(0.0, maxScore, null, "RULE", "复合题缺少小题定义。")
        }
        val givenList = decodeCompositeAnswers(given, subs.size)
        var score = 0.0
        var right = 0
        val subResults = ArrayList<SubResult>()
        for (i in subs.indices) {
            val sub = subs[i]
            val userAnswer = givenList[i]
            val subMax = sub.score ?: 0.0
            val correct = matchesSub(sub, userAnswer)
            val earned = if (correct) subMax else 0.0
            if (correct) right++
            score += earned
            subResults.add(
                SubResult(sub.stem, userAnswer, sub.answer, correct, earned, subMax, sub.explanation)
            )
        }
        // 分数保留两位（与后端 setScale(2, HALF_UP) 一致）。
        val rounded = Math.round(score * 100.0) / 100.0
        return Graded(
            rounded,
            maxScore,
            subs.isNotEmpty() && right == subs.size,
            "RULE",
            "答对 $right/${subs.size} 个小题。",
            subResults,
        )
    }

    /** 小题比对：有选项=全文比对；无选项=~ 变体（后端 matchesSub）。 */
    private fun matchesSub(sub: SubQuestion, given: String): Boolean {
        if (given.isBlank() || sub.answer.isNullOrBlank()) return false
        val choice = sub.options.isNotEmpty()
        if (choice) {
            return normalize(sub.answer) == normalize(given)
        }
        return sub.answer.split(ANSWER_SEPARATOR).any {
            it.isNotBlank() && normalize(it) == normalize(given)
        }
    }

    private fun gradeObjective(type: String, bankAnswer: String, given: String): Boolean {
        if (given.isBlank()) return false
        if (type == "FILL_BLANK") {
            val normalized = normalize(given)
            return bankAnswer.split(ANSWER_SEPARATOR).any {
                it.isNotBlank() && normalize(it) == normalized
            }
        }
        return normalize(bankAnswer) == normalize(given)
    }

    private fun normalize(value: String): String =
        value.trim().replace(Regex("\\s+"), " ").lowercase()
}
