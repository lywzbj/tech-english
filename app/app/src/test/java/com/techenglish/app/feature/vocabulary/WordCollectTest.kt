package com.techenglish.app.feature.vocabulary

import com.techenglish.app.core.db.PracticeQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordCollectTest {

    @Test
    fun extractsUniqueEnglishWordsAndSkipsSingleLetters() {
        val words = extractEnglishWords(
            listOf(
                "The quick brown fox visits a lab; the fox's quick run.",
                "Another sentence with brown and laboratory.",
            )
        )

        assertEquals(
            listOf(
                "The", "quick", "brown", "fox", "visits", "lab", "fox's", "run",
                "Another", "sentence", "with", "and", "laboratory",
            ),
            words.map { it.word },
        )
        assertTrue(words.first { it.word == "fox" }.context.contains("The quick brown fox"))
        assertTrue(words.first { it.word == "laboratory" }.context.contains("laboratory"))
    }

    @Test
    fun extractsWordsFromAllPartsOfQuestion() {
        val question = PracticeQuestion(
            linkId = 1L,
            questionId = 2L,
            sortOrder = 0,
            score = 5.0,
            type = "CLOZE",
            prompt = "Fill in the blank using the word \"resilience\".",
            optionsJson = "[]",
            answer = "A",
            explanation = null,
            material = "Students showed great resilience during the experiment.",
            subQuestionsJson = """[{"stem":"Choose the best option","options":["adaptable","fragile"]}]""",
        )

        val words = extractQuestionWords(question).map { it.word }
        assertTrue(words.contains("resilience"))
        assertTrue(words.contains("Students"))
        assertTrue(words.contains("experiment"))
        assertTrue(words.contains("adaptable"))
        assertTrue(words.contains("fragile"))
    }
}
