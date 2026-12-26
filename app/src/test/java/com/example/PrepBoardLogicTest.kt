package com.example

import com.example.data.BoardMode
import com.example.data.InterviewAiService
import com.example.data.MasteryLevel
import com.example.data.MessageRole
import com.example.data.SourceLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PrepBoardLogicTest {

    private val aiService = InterviewAiService()

    @Test
    fun `safe enum parsers handle unknown values cleanly`() {
        assertEquals(BoardMode.INTERVIEW, BoardMode.safeParse("UNKNOWN"))
        assertEquals(SourceLanguage.EN, SourceLanguage.safeParse(null))
        assertEquals(MasteryLevel.NEW, MasteryLevel.safeParse("BAD"))
        assertEquals(MessageRole.MODEL, MessageRole.safeParse("INVALID"))
        assertEquals(BoardMode.COACH_ANSWER, BoardMode.safeParse("COACH_ANSWER"))
        assertEquals(SourceLanguage.MIXED, SourceLanguage.safeParse("MIXED"))
    }

    @Test
    fun `parseCoachingJson extracts structured coaching fields accurately`() {
        val raw = """
            {
              "reply": "Good effort! Let us sharpen one verb tense.",
              "relatedQuestion": "Tell me about Pakistan.",
              "nextQuestion": "What makes Pakistan's geography unique?",
              "correctedVersion": "Pakistan is a culturally rich country in South Asia.",
              "mistakes": ["Grammar: 'Pakistan have' -> 'Pakistan has' (singular subject)"],
              "improvements": ["Add a specific example like K2 or Indus Valley."],
              "englishFromUrdu": "Pakistan is blessed with diverse regions.",
              "sourceLanguage": "MIXED",
              "score": 8,
              "sourceLabel": "Teacher Feedback",
              "suggestedTopic": "Pakistan"
            }
        """.trimIndent()

        val result = aiService.parseCoachingJson(raw, "General", "")
        assertEquals("Good effort! Let us sharpen one verb tense.", result.reply)
        assertEquals("Tell me about Pakistan.", result.relatedQuestion)
        assertEquals(SourceLanguage.MIXED, result.sourceLanguage)
        assertEquals(8, result.score)
        assertEquals(1, result.mistakes.size)
        assertEquals("Pakistan", result.suggestedTopic)
    }

    @Test
    fun `parseCoachingJson falls back gracefully on malformed text`() {
        val result = aiService.parseCoachingJson("Great answer, keep going!", "Career", "Tell me about yourself")
        assertEquals("Great answer, keep going!", result.reply)
        assertEquals("Tell me about yourself", result.relatedQuestion)
        assertNull(result.score)
        assertTrue(result.mistakes.isEmpty())
    }

    @Test
    fun `parseCoachingJson treats negative score as ungraded`() {
        val raw = """{"reply":"Ready for question 1?","relatedQuestion":"Intro","score":-1}"""
        val result = aiService.parseCoachingJson(raw, "Pakistan", "")
        assertNull(result.score)
    }
}
