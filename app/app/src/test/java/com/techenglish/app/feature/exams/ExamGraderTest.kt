package com.techenglish.app.feature.exams

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 与后端 ExamGradingServiceTest 同一组行为契约：选项全文比对（大小写/空白容忍）、
 * ~ 变体、复合题逐小题部分分、主观题 pending、畸形复合答案兜底。
 */
class ExamGraderTest {

    @Test
    fun objectiveItemsScoreByFullTextWithCaseAndWhitespaceTolerance() {
        val mcq = ExamGrader.grade(
            "MCQ", """["went","goes"]""", "went", " Went ", 2.0,
        )
        assertTrue(mcq.correct!!)
        assertEquals(2.0, mcq.score, 1e-9)

        val tf = ExamGrader.grade("TRUE_FALSE", """["TRUE","FALSE"]""", "FALSE", "false", 2.0)
        assertTrue(tf.correct!!)
    }

    @Test
    fun fillBlankAcceptsTildeSeparatedVariants() {
        val graded = ExamGrader.grade(
            "FILL_BLANK", "[]", "was published~published", "Published", 1.0,
        )
        assertTrue(graded.correct!!)
        assertEquals(1.0, graded.score, 1e-9)

        val wrong = ExamGrader.grade("FILL_BLANK", "[]", "was published~published", "publishing", 1.0)
        assertFalse(wrong.correct!!)
    }

    @Test
    fun blankAnswerScoresZeroWithoutError() {
        val graded = ExamGrader.grade("MCQ", """["a","b"]""", "a", "   ", 2.0)
        assertFalse(graded.correct!!)
        assertEquals(0.0, graded.score, 1e-9)
    }

    @Test
    fun compositeGradesEachSubQuestionWithPartialCredit() {
        val subs = """
            [{"stem":"41","options":["when","that"],"answer":"when","explanation":"定语从句","score":1},
             {"stem":"42","options":[],"answer":"arrived~had arrived","explanation":"时态","score":2}]
        """.trimIndent()
        val graded = ExamGrader.grade(
            "CLOZE", "[]", "", ExamGrader.encodeCompositeAnswers(listOf("that", "had arrived")), 3.0, subs,
        )
        assertEquals(2.0, graded.score, 1e-9)
        assertFalse(graded.correct!!)
        assertEquals(2, graded.subResults.size)
        assertFalse(graded.subResults[0].correct)
        assertTrue(graded.subResults[1].correct)
        assertEquals(2.0, graded.subResults[1].score, 1e-9)
        assertTrue(graded.feedback.contains("答对 1/2"))
    }

    @Test
    fun compositeAllRightIsCorrect() {
        val subs = """
            [{"stem":"Q1","options":["every day","Mondays"],"answer":"every day","score":2},
             {"stem":"Q2","options":["Yes","No"],"answer":"Yes","score":2}]
        """.trimIndent()
        val graded = ExamGrader.grade(
            "READING", "[]", "",
            ExamGrader.encodeCompositeAnswers(listOf("every day", "yes")), 4.0, subs,
        )
        assertTrue(graded.correct!!)
        assertEquals(4.0, graded.score, 1e-9)
    }

    @Test
    fun compositeBlankAnswerScoresAllSubQuestionsZero() {
        val subs = """
            [{"stem":"41","options":["when","that"],"answer":"when","score":1},
             {"stem":"42","options":["where","which"],"answer":"where","score":1}]
        """.trimIndent()
        val graded = ExamGrader.grade("CLOZE", "[]", "", "   ", 2.0, subs)
        assertEquals(0.0, graded.score, 1e-9)
        assertFalse(graded.correct!!)
        assertTrue(graded.subResults.all { !it.correct })
    }

    @Test
    fun dialogueBankChoiceAndWordFormGradeLocally() {
        val dialogueSubs = """
            [{"stem":"1","answerMode":"BANK_CHOICE","options":[],"answer":"How are you?","score":1}]
        """.trimIndent()
        val dialogue = ExamGrader.grade(
            "DIALOGUE", "[]", "", ExamGrader.encodeCompositeAnswers(listOf("How are you?")), 1.0,
            dialogueSubs, wordBankJson = """["How are you?","Bye."]""",
        )
        assertTrue(dialogue.correct!!)
        assertEquals(1.0, dialogue.score, 1e-9)
        assertEquals("BANK_CHOICE", dialogue.subResults[0].answerMode)

        val wordSubs = """
            [{"stem":"1","answerMode":"FILL","options":[],"answer":"best~the best","score":2}]
        """.trimIndent()
        val wordForm = ExamGrader.grade(
            "WORD_FORM", "[]", "", ExamGrader.encodeCompositeAnswers(listOf("the best")), 2.0,
            wordSubs, wordBankJson = """["good","care"]""",
        )
        assertTrue(wordForm.correct!!)
        assertEquals(2.0, wordForm.score, 1e-9)
    }

    @Test
    fun openReadingSubquestionIsPendingWhileObjectivePartStillScores() {
        val subs = """
            [{"stem":"Q1","answerMode":"CHOICE","options":["a","b"],"answer":"a","score":2},
             {"stem":"Why?","answerMode":"OPEN","options":[],"answer":"Because ...","score":2}]
        """.trimIndent()
        val graded = ExamGrader.grade(
            "READING", "[]", "",
            ExamGrader.encodeCompositeAnswers(listOf("a", "My sentence.")), 4.0, subs,
        )
        assertTrue(graded.pending)
        assertEquals(2.0, graded.score, 1e-9)
        assertNull(graded.correct)
        assertTrue(graded.subResults[0].correct)
        assertTrue(graded.subResults[1].pending)
        assertFalse(graded.subResults[1].correct)

        val restored = ExamGrader.decodeBreakdown(
            "READING", null, subs,
            ExamGrader.encodeCompositeAnswers(listOf("a", "My sentence.")),
            ExamGrader.encodeBreakdown(graded),
        )
        assertEquals(2, restored.size)
        assertTrue(restored[1].pending)
        assertEquals("OPEN", restored[1].answerMode)
    }

    @Test
    fun blankOpenSubquestionScoresZeroWithoutPending() {
        val subs = """
            [{"stem":"Why?","answerMode":"OPEN","options":[],"answer":"Because ...","score":2}]
        """.trimIndent()
        val graded = ExamGrader.grade("READING", "[]", "", "", 2.0, subs)
        assertFalse(graded.pending)
        assertFalse(graded.correct!!)
        assertTrue(graded.feedback.contains("答对 0/1"))
        assertTrue(graded.subResults[0].feedback!!.contains("未作答"))
    }

    @Test
    fun malformedCompositeAnswerFallsBackToFirstSubQuestion() {
        val subs = """
            [{"stem":"41","options":["when","that"],"answer":"when","score":1},
             {"stem":"42","options":["where","which"],"answer":"where","score":1}]
        """.trimIndent()
        // 不是合法 JSON 数组：整串落到第一个小题（后端 parseUserAnswers 兜底）。
        val decoded = ExamGrader.decodeCompositeAnswers("when", 2)
        assertEquals(listOf("when", ""), decoded)
    }

    @Test
    fun subjectiveItemsArePendingUntilServerSync() {
        val graded = ExamGrader.grade("WRITING", "[]", "model essay", "my own essay", 4.0)
        assertNull(graded.correct)
        assertEquals(0.0, graded.score, 1e-9)
        assertEquals("AI", graded.judgedBy)
        assertTrue(graded.pending)

        val blank = ExamGrader.grade("WRITING", "[]", "model essay", "  ", 4.0)
        assertFalse(blank.pending)
        assertTrue(blank.feedback.contains("未作答"))
    }

    @Test
    fun skippedPracticeQuestionScoresZeroAsWrong() {
        val skipped = ExamGrader.grade(
            "MCQ", """["a","b"]""", "a", "a", 2.0, skipped = true,
        )
        assertFalse(skipped.correct!!)
        assertEquals(0.0, skipped.score, 1e-9)
        assertTrue(skipped.feedback.contains("不会做"))

        val skippedWriting = ExamGrader.grade(
            "WRITING", "[]", "model", "my essay", 4.0, skipped = true,
        )
        assertFalse(skippedWriting.correct!!)
        assertFalse(skippedWriting.pending)
        assertEquals("AI", skippedWriting.judgedBy)
    }

    @Test
    fun allBlankCompositeAnswerEncodesToEmptyString() {
        assertEquals("", ExamGrader.encodeCompositeAnswers(listOf("", "  ")))
        assertTrue(ExamGrader.isResolved("CLOZE", """[{"stem":"1"}]""", "", false).not())
        assertTrue(ExamGrader.isResolved("CLOZE", """[{"stem":"1"}]""", "[]", true))
    }

    @Test
    fun encodingAndDecodingRoundTripCompositeAnswers() {
        val encoded = ExamGrader.encodeCompositeAnswers(listOf("a", "", "c"))
        val decoded = ExamGrader.decodeCompositeAnswers(encoded, 3)
        assertEquals(listOf("a", "", "c"), decoded)
    }
}
