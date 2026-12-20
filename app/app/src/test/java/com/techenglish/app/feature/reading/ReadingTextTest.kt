package com.techenglish.app.feature.reading

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 阅读摘录规范化、选中单词清洗与笔记 AI 解析。 */
class ReadingTextTest {

    @Test
    fun excerptNormalizationCollapsesWhitespaceOnly() {
        assertEquals(
            "A sentence from the article.",
            ReadingText.normalizeExcerpt("  A sentence\n\tfrom   the article. "),
        )
        assertEquals("A b", ReadingText.normalizeExcerpt("  A   b "))
    }

    @Test
    fun lookupWordNormalizationExtractsSingleEnglishWord() {
        assertEquals("database", ReadingText.normalizeLookupWord("database"))
        assertEquals("company", ReadingText.normalizeLookupWord("  (company), "))
        assertEquals("well-known", ReadingText.normalizeLookupWord("'well-known'"))
        assertEquals("don't", ReadingText.normalizeLookupWord("don't"))
        assertEquals("", ReadingText.normalizeLookupWord("a"))
        assertEquals("", ReadingText.normalizeLookupWord("中文"))
        assertEquals("", ReadingText.normalizeLookupWord("  --  "))
    }

    @Test
    fun parsesAiExplanationJsonDefensively() {
        val ai = parseReadingNoteAi(
            """
            {
              "translation": "翻译",
              "structure": "主句 + 定语从句",
              "grammar": {"point":"定语从句","summary":"说明","cefrLevel":"B1","explanation":"详细"},
              "grammarPoints":[{"name":"非限制性定语从句","explanation":"解释","example":"ex","cefrLevel":"B2"}],
              "commonMistakes":[{"wrong":"bad","right":"good","explanation":"原因"},{"wrong":"missing"}],
              "collocations":[{"name":"take advantage of","explanation":"利用"}],
              "unknownField": 123
            }
            """.trimIndent()
        )
        assertTrue(ai != null)
        assertEquals("翻译", ai!!.translation)
        assertEquals("定语从句", ai.grammarPoint)
        assertEquals(1, ai.grammarPoints.size)
        assertEquals(1, ai.commonMistakes.size)
        assertEquals("good", ai.commonMistakes[0].right)
        assertEquals(1, ai.collocations.size)
        assertNull(parseReadingNoteAi("not json"))
        assertNull(parseReadingNoteAi("{}"))
    }
}
