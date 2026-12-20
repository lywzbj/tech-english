package com.techenglish.app.core.sync

import com.techenglish.app.core.network.PushReadingNotesRequest
import com.techenglish.app.core.network.ReadingAnswerItem
import com.techenglish.app.core.network.ReadingNotePushRow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 阅读同步载荷：本地答题快照与笔记推送字段必须能被 kotlinx.serialization 正常读写。 */
class ReadingSyncCodecTest {

    @Test
    fun readingAnswersRoundTrip() {
        val items = listOf(
            ReadingAnswerItem(questionId = 10L, answer = "A"),
            ReadingAnswerItem(questionId = 11L, answer = ""),
        )
        val encoded = encodeReadingAnswers(items)
        assertTrue(encoded.contains("\"questionId\":10"))
        assertEquals(items, decodeReadingAnswers(encoded))
        assertEquals(emptyList<ReadingAnswerItem>(), decodeReadingAnswers("bad-json"))
    }

    @Test
    fun readingNotePushPayloadCarriesLocalIdAndDeleteFlag() {
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            coerceInputValues = true
        }
        val payload = PushReadingNotesRequest(
            listOf(
                ReadingNotePushRow(
                    localId = -101L,
                    articleId = 7L,
                    noteType = "SENTENCE",
                    selectedText = "A sentence",
                    memo = "memo",
                ),
                ReadingNotePushRow(
                    localId = 55L,
                    serverId = 55L,
                    articleId = 7L,
                    noteType = "SENTENCE",
                    selectedText = "A sentence",
                    deleted = 1,
                ),
            )
        )
        val encoded = json.encodeToString(payload)
        assertTrue(encoded.contains("\"localId\":-101"))
        assertFalse(encoded.contains("\"serverId\":null"))
        assertTrue(encoded.contains("\"deleted\":1"))
        assertTrue(encoded.contains("\"memo\":\"memo\""))
    }
}
