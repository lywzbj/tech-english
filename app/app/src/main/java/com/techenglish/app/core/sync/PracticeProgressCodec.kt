package com.techenglish.app.core.sync

import com.techenglish.app.core.network.AnswerItem
import com.techenglish.app.core.network.PracticeProgressDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 本地练习进度 JSON 格式（answers 的 key 为 questionId 字符串）。 */
@Serializable
data class SavedPracticeProgress(
    val answers: Map<String, String> = emptyMap(),
    val skipped: List<Long> = emptyList(),
    val lastIndex: Int = 0,
)

val PracticeProgressJson: Json = Json { ignoreUnknownKeys = true }

/** 转成同步接口的答案列表（含「不会做」标记），按题号排序保证幂等。 */
fun SavedPracticeProgress.toAnswerItems(): List<AnswerItem> {
    val ids = (answers.keys.mapNotNull { it.toLongOrNull() } + skipped).distinct().sorted()
    return ids.map { id ->
        val isSkipped = id in skipped
        AnswerItem(
            questionId = id,
            answer = if (isSkipped) "" else answers[id.toString()].orEmpty(),
            skipped = isSkipped,
        )
    }
}

fun List<AnswerItem>.toSavedPracticeProgress(lastIndex: Int): SavedPracticeProgress {
    val answers = LinkedHashMap<String, String>()
    val skipped = ArrayList<Long>()
    forEach { item ->
        if (item.skipped) skipped.add(item.questionId)
        answers[item.questionId.toString()] = if (item.skipped) "" else (item.answer ?: "")
    }
    return SavedPracticeProgress(answers = answers, skipped = skipped, lastIndex = lastIndex)
}

fun PracticeProgressDto.toSavedPracticeProgress(): SavedPracticeProgress =
    answers.toSavedPracticeProgress(lastQuestionIndex)
