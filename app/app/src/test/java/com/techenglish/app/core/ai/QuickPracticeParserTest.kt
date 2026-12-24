package com.techenglish.app.core.ai

import com.techenglish.app.core.network.QuickPracticeQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickPracticeParserTest {

    @Test
    fun parsesFencedJsonAndCanonicalisesLettersAndTrueFalse() {
        val raw = """
            ```json
            {
              "items": [
                {
                  "type": "mcq",
                  "prompt": "Which sentence is correct?",
                  "options": ["If I were you, I would wait.", "If I am you, I wait.", "If I was you, wait.", "If I be you, wait."],
                  "answer": "A",
                  "explanation": "虚拟语气用 were。",
                  "subPoint": "虚拟语气"
                },
                {
                  "type": "TRUE_FALSE",
                  "prompt": "We use 'were' after 'if I' in this pattern.",
                  "options": [],
                  "answer": "true",
                  "explanation": "与现在事实相反时用 were。",
                  "subPoint": "虚拟语气"
                }
              ]
            }
            ```
        """.trimIndent()

        val parsed = QuickPracticeParser.parse(raw)
        val validated = QuickPracticeParser.validate(parsed, 2, 1, 1)

        assertEquals(2, validated.size)
        assertEquals("MCQ", validated[0].type)
        assertEquals("If I were you, I would wait.", validated[0].answer)
        assertEquals("TRUE_FALSE", validated[1].type)
        assertEquals(listOf("TRUE", "FALSE"), validated[1].options)
        assertEquals("TRUE", validated[1].answer)
    }

    @Test
    fun rejectsWrongQuestionCountAndWrongTypeMix() {
        val items = listOf(
            mcq("Question 1"),
            mcq("Question 2"),
        )
        assertThrowsMessage("要求 3 道") {
            QuickPracticeParser.validate(items, 3, 2, 1)
        }
        assertThrowsMessage("配比") {
            QuickPracticeParser.validate(items, 2, 1, 1)
        }
    }

    @Test
    fun rejectsDuplicatePromptAndAnswerOutsideOptions() {
        val duplicate = listOf(mcq("Same question"), mcq(" same   question "))
        assertThrowsMessage("重复") {
            QuickPracticeParser.validate(duplicate, 2, 2, 0)
        }

        val invalid = listOf(
            mcq("Question").copy(answer = "not in options"),
            mcq("Question 2"),
        )
        assertThrowsMessage("答案不在选项中") {
            QuickPracticeParser.validate(invalid, 2, 2, 0)
        }
    }

    @Test
    fun rejectsUnknownTypeAndMissingSubPoint() {
        val unsupported = listOf(
            mcq("Question").copy(type = "CLOZE"),
            mcq("Question 2"),
        )
        assertThrowsMessage("题型不支持") {
            QuickPracticeParser.validate(unsupported, 2, 2, 0)
        }
        val missingPoint = listOf(
            mcq("Question").copy(subPoint = " "),
            mcq("Question 2"),
        )
        assertThrowsMessage("知识点标签") {
            QuickPracticeParser.validate(missingPoint, 2, 2, 0)
        }
    }

    @Test
    fun malformedJsonHasReadableError() {
        assertThrowsMessage("有效 JSON") {
            QuickPracticeParser.parse("not json")
        }
    }

    @Test
    fun trueFalseAnswerVariantsNormalise() {
        val items = listOf(
            QuickPracticeQuestion(
                type = "TRUE_FALSE",
                prompt = "Statement 1",
                options = emptyList(),
                answer = "正确",
                explanation = "解析",
                subPoint = "虚拟语气",
            ),
            QuickPracticeQuestion(
                type = "TRUE_FALSE",
                prompt = "Statement 2",
                options = emptyList(),
                answer = "F",
                explanation = "解析",
                subPoint = "虚拟语气",
            ),
        )
        val validated = QuickPracticeParser.validate(items, 2, 0, 2)
        assertEquals("TRUE", validated[0].answer)
        assertEquals("FALSE", validated[1].answer)
        assertTrue(validated.all { it.options == listOf("TRUE", "FALSE") })
    }

    private fun mcq(prompt: String) = QuickPracticeQuestion(
        type = "MCQ",
        prompt = prompt,
        options = listOf("a", "b", "c", "d"),
        answer = "a",
        explanation = "解析",
        subPoint = "虚拟语气",
    )

    private fun assertThrowsMessage(expected: String, block: () -> Unit) {
        val error = runCatching(block).exceptionOrNull()
        assertTrue("expected QuickPracticeException, got $error", error is QuickPracticeException)
        assertTrue(
            "expected message to contain '$expected', got '${error?.message}'",
            error?.message.orEmpty().contains(expected),
        )
    }
}
