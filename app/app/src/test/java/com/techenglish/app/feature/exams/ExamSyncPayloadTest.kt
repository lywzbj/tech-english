package com.techenglish.app.feature.exams

import com.techenglish.app.core.network.AnswerItem
import com.techenglish.app.core.network.PushAttemptRequest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 离线同步载荷需带做题模式与「不会做」标记，服务端才能按练习语义判分并写入历史。 */
class ExamSyncPayloadTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    @Test
    fun practicePushSerializesModeAndSkippedFlag() {
        val payload = PushAttemptRequest(
            paperId = 10L,
            elapsedSeconds = null,
            answers = listOf(
                AnswerItem(questionId = 7L, answer = "", skipped = true),
                AnswerItem(questionId = 8L, answer = "went", skipped = false),
            ),
            mode = EXAM_MODE_PRACTICE,
        )
        val encoded = json.encodeToString(payload)
        assertTrue(encoded.contains("\"mode\":\"PRACTICE\""))
        assertTrue(encoded.contains("\"skipped\":true"))
        assertTrue(encoded.contains("\"questionId\":7"))
        // skipped=false 可省略，服务端默认按 false 处理。
        assertFalse(encoded.contains("\"skipped\":false"))
    }
}
