package com.techenglish.app.feature.exams

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 本地判分器：规则与后端 ExamGradingService 保持一致——
 * - normalize：strip + 空白折叠 + lowercase；
 * - MCQ/TRUE_FALSE：选项全文比对；
 * - FILL_BLANK：`~` 分隔变体；
 * - 复合题：逐小题判分；BANK_CHOICE 比对句框文本，FILL 比对 `~` 变体；
 * - OPEN 开放小题无法离线判分，标记 pending，联网同步后由服务器回填。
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
        val answerMode: String? = null,
    )

    data class Graded(
        val score: Double,
        val maxScore: Double,
        val correct: Boolean?,
        /** RULE=本地规则判分；AI=需要服务器（主观题/开放小题 pending）。 */
        val judgedBy: String,
        val feedback: String,
        val subResults: List<SubResult> = emptyList(),
        /** 开放小题待联网评分：本地分数不是最终成绩。 */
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
        val answerMode: String? = null,
        val judgedBy: String? = null,
        val feedback: String? = null,
        val pending: Boolean = false,
    )

    fun isComposite(type: String): Boolean =
        type == "CLOZE" || type == "READING" || type == "DIALOGUE" || type == "WORD_FORM"

    fun isSubjective(type: String): Boolean =
        type == "WRITING" || type == "TRANSFORM" || type == "TRANSLATE" || type == "PRODUCE"

    fun isChoice(type: String): Boolean = type == "MCQ" || type == "TRUE_FALSE"

    @Serializable
    private data class StoredBreakdown(val items: List<StoredLine> = emptyList())

    @Serializable
    private data class StoredLine(
        val correct: Boolean = false,
        val score: Double = 0.0,
        val judgedBy: String? = null,
        val feedback: String? = null,
        val pending: Boolean = false,
    )

    /** 复合题逐小题明细编码进 attempt.feedback，历史回看可直接还原。 */
    fun encodeBreakdown(graded: Graded): String? {
        if (graded.subResults.isEmpty()) return null
        val stored = StoredBreakdown(graded.subResults.map {
            StoredLine(it.correct, it.score, it.judgedBy, it.feedback, it.pending)
        })
        return runCatching { json.encodeToString(stored) }.getOrNull()
    }

    /**
     * 从服务器/本地保存的 feedback 明细还原复合题逐小题结果。旧数据或普通文本
     * 返回空列表，由调用方退化到整题展示。
     */
    fun decodeBreakdown(
        type: String,
        wordBankJson: String?,
        subQuestionsJson: String?,
        answerJson: String?,
        feedbackJson: String?,
    ): List<SubResult> {
        if (feedbackJson.isNullOrBlank() || !feedbackJson.trimStart().startsWith("{")) return emptyList()
        val stored = runCatching { json.decodeFromString<StoredBreakdown>(feedbackJson) }.getOrNull()
            ?: return emptyList()
        val subs = parseSubQuestions(subQuestionsJson)
        if (subs.isEmpty() || stored.items.size != subs.size) return emptyList()
        val bank = parseOptions(wordBankJson)
        val given = decodeCompositeAnswers(answerJson, subs.size)
        return subs.mapIndexed { index, sub ->
            val line = stored.items[index]
            SubResult(
                stem = sub.stem,
                yourAnswer = given[index],
                correctAnswer = sub.answer,
                correct = line.correct,
                score = line.score,
                maxScore = sub.score ?: 0.0,
                explanation = sub.explanation,
                answerMode = resolveMode(type, sub, bank),
                judgedBy = line.judgedBy,
                feedback = line.feedback,
                pending = line.pending,
            )
        }
    }

    fun parseOptions(optionsJson: String?): List<String> =
        runCatching { json.decodeFromString<List<String>>(optionsJson ?: "[]") }.getOrElse { emptyList() }

    fun parseSubQuestions(subQuestionsJson: String?): List<SubQuestion> =
        runCatching { json.decodeFromString<List<SubQuestion>>(subQuestionsJson ?: "[]") }
            .getOrElse { emptyList() }

    /** 旧数据没有 answerMode 时按题型和结构推断，与后端一致。 */
    fun resolveMode(type: String, sub: SubQuestion, wordBank: List<String>): String {
        val explicit = sub.answerMode?.trim()?.uppercase()
        if (explicit in setOf("CHOICE", "BANK_CHOICE", "FILL", "OPEN")) return explicit!!
        val hasOptions = sub.options.any { it.isNotBlank() }
        val hasBank = wordBank.any { it.isNotBlank() }
        return when (type) {
            "DIALOGUE" -> if (hasBank && !hasOptions) "BANK_CHOICE" else "FILL"
            "WORD_FORM" -> "FILL"
            else -> if (hasOptions) "CHOICE" else "FILL"
        }
    }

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
        wordBankJson: String? = null,
    ): Graded {
        val bankAnswer = answer.orEmpty()
        if (isComposite(type)) {
            return gradeComposite(
                type, wordBankJson, subQuestionsJson,
                if (skipped) "" else given, maxScore, skipped,
            )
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

    private fun gradeComposite(
        type: String,
        wordBankJson: String?,
        subQuestionsJson: String?,
        given: String,
        maxScore: Double,
        skipped: Boolean,
    ): Graded {
        val subs = parseSubQuestions(subQuestionsJson)
        if (subs.isEmpty()) {
            return Graded(0.0, maxScore, null, "RULE", "复合题缺少小题定义。")
        }
        val bank = parseOptions(wordBankJson)
        val givenList = decodeCompositeAnswers(given, subs.size)
        var score = 0.0
        var right = 0
        var usesAi = false
        var hasPending = false
        val subResults = ArrayList<SubResult>()
        for (i in subs.indices) {
            val sub = subs[i]
            val userAnswer = givenList[i]
            val subMax = sub.score ?: 0.0
            val mode = resolveMode(type, sub, bank)
            if (mode == "OPEN") {
                usesAi = true
                if (userAnswer.isBlank()) {
                    val feedback = if (skipped) "已标记不会做，本题按 0 分计。" else "未作答，本题按 0 分计。"
                    subResults.add(
                        SubResult(
                            sub.stem, userAnswer, sub.answer, false, 0.0, subMax,
                            sub.explanation, mode, "AI", feedback, pending = false,
                        )
                    )
                } else {
                    hasPending = true
                    subResults.add(
                        SubResult(
                            sub.stem, userAnswer, sub.answer, false, 0.0, subMax,
                            sub.explanation, mode, "AI", "待联网评分。", pending = true,
                        )
                    )
                }
                continue
            }
            val correct = matchesSub(mode, sub, userAnswer)
            val earned = if (correct) subMax else 0.0
            if (correct) right++
            score += earned
            val feedback = when {
                correct -> "回答正确。"
                skipped -> "已标记不会做，本题按错题计。"
                else -> "回答错误，见解析。"
            }
            subResults.add(
                SubResult(
                    sub.stem, userAnswer, sub.answer, correct, earned, subMax,
                    sub.explanation, mode, "RULE", feedback, pending = false,
                )
            )
        }
        val rounded = Math.round(score * 100.0) / 100.0
        val correct = if (hasPending) null else right == subs.size
        val feedback = if (hasPending) {
            if (subResults.any { !it.pending }) {
                "客观小题已判，开放题将在联网同步后由 AI 评分。"
            } else {
                "开放题将在联网同步后由 AI 评分。"
            }
        } else {
            "答对 $right/${subs.size} 个小题。"
        }
        return Graded(
            rounded,
            maxScore,
            correct,
            if (usesAi) "AI" else "RULE",
            feedback,
            subResults,
            pending = hasPending,
        )
    }

    /** 小题比对：选择类比对全文；填空题比对 `~` 变体（后端 matchesSub）。 */
    private fun matchesSub(mode: String, sub: SubQuestion, given: String): Boolean {
        if (given.isBlank() || sub.answer.isNullOrBlank()) return false
        if (mode == "CHOICE" || mode == "BANK_CHOICE") {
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
