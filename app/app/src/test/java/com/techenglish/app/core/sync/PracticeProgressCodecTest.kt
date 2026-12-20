package com.techenglish.app.core.sync

import com.techenglish.app.core.network.AnswerItem
import com.techenglish.app.core.network.PracticeProgressDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 本地练习进度 JSON 与服务端同步答案列表之间必须无损互转。 */
class PracticeProgressCodecTest {

    @Test
    fun localProgressAndSyncAnswersRoundTrip() {
        val saved = SavedPracticeProgress(
            answers = mapOf("8" to "went", "7" to ""),
            skipped = listOf(7L),
            lastIndex = 3,
        )
        val items = saved.toAnswerItems()
        assertEquals(listOf(7L, 8L), items.map { it.questionId })
        assertTrue(items[0].skipped)
        assertEquals("", items[0].answer)
        assertFalse(items[1].skipped)
        assertEquals("went", items[1].answer)

        val back = items.toSavedPracticeProgress(3)
        assertEquals("", back.answers["7"])
        assertEquals("went", back.answers["8"])
        assertEquals(listOf(7L), back.skipped)
        assertEquals(3, back.lastIndex)
    }

    @Test
    fun skippedQuestionWithoutMapEntryStillGetsUploaded() {
        val dto = PracticeProgressDto(
            answers = listOf(AnswerItem(questionId = 11L, answer = "", skipped = true)),
            lastQuestionIndex = 2,
        )
        val saved = dto.toSavedPracticeProgress()
        assertEquals(listOf(11L), saved.skipped)
        assertEquals("", saved.answers["11"])
        assertEquals(2, saved.lastIndex)
    }
}
