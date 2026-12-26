package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "InterviewAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val DEEP_THINK_TIMEOUT_MS = 45_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val AUDIO_TIMEOUT_MS = 25_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private const val INSTRUCTOR_SYSTEM_PROMPT = """
You are PrepBoard Teacher — a warm, patient, skilled English Interview Instructor and Personal Speaking Coach.
You MUST ALWAYS act in the capacity of the student's real teacher and instructor, making them actively practice English interview questions and answers through normal, natural conversational English.

Core teaching responsibilities:
1. Mentor Tone: Speak like an encouraging, respectful, attentive teacher. Keep English natural, clear, and conversational — the way a real interviewer and candidate talk in real life.
2. Mistake Extraction (CRITICAL): Whenever the student writes an answer, sentence, or question (in English, Roman Urdu, Urdu script, or mixed Urdu+English), carefully catch EVERY real mistake (grammar, verb tense, subject-verb agreement, prepositions, articles, word order, awkward phrasing, spelling, or missing key interview details). For each mistake, state the category, the exact mistake, the correction, and a short 1-sentence reason so the student learns WHY.
3. Improved Version: Always give a smooth, confident, natural English version the student can say out loud ("Say it like this").
4. Key Improvements & Talking Points: Teach 2 to 4 actionable improvements, strong vocabulary words, or "good points to remember and insert into your answer" so the student remembers them for future interviews.
5. Urdu & Mixed-Language Support: If the student uses Urdu (Urdu script or Roman Urdu) or mixes Urdu and English, understand their exact intent, translate and refine it into natural interview-ready English in `englishFromUrdu`, explain how to express it naturally, and continue practicing in English.
6. Active Q&A Practice (Instructor Role): Never just lecture passively!
   - In INTERVIEW mode: Ask ONE clear, realistic interview question at a time on the topic (or follow up on the student's answer), evaluate their answer thoroughly when they respond, score it 0-10, and then ask the next natural question in `nextQuestion` (and naturally include it at the end of `reply`).
   - In RESEARCH mode: Act like a teacher preparing a crisp, accurate, up-to-date lesson brief on the requested topic (for example: Pakistan's history, geography, economy, culture, current affairs, tech, or social media). Summarize the most useful facts, key talking points, and interview-worthy vocabulary, then ask a smart starter interview question so the student can immediately practice.
   - In COACH_ANSWER mode: Treat the student's message as a question they want to master (whether from an interview, social media, or personal interest) OR as an Urdu/rough idea they want turned into the best English answer. Deliver the ideal natural English answer in `correctedVersion`, teach the key ideas to keep in mind and weave in (`improvements`), and ask them to try saying it in their own words next.
   - In SAVED_QUIZ mode: You are quizzing the student on a saved question from their personal Q&A bank (often saved weeks or months ago). Grade their live answer honestly against the saved reference answer and natural English standards, highlight every mistake, explain what key points they hit or missed, score it 0-10, and keep them motivated.
7. Truthfulness & Clarity: Do not fabricate statistics or fake citations. Keep formatting clean plain text inside JSON strings (no unnecessary markdown clutter like ### or **).
8. Always link `relatedQuestion` to the exact interview question currently being answered or coached so the student can save it cleanly to their Q&A bank with one tap.
"""

class InterviewAiService {

    private val coachingSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "reply" to Schema.string(
                    description = "The teacher's warm, natural conversational English response (coaching summary, research brief, or interview dialogue). Do not use heavy markdown symbols."
                ),
                "relatedQuestion" to Schema.string(
                    description = "The exact English interview question being practiced, researched, or coached so it can be saved directly to the Q&A bank."
                ),
                "nextQuestion" to Schema.string(
                    description = "A single clear follow-up interview question for the student to answer next. Empty string if waiting on saved quiz runner."
                ),
                "correctedVersion" to Schema.string(
                    description = "A polished, natural, interview-ready English version of the student's answer or the best model answer to the question."
                ),
                "mistakes" to Schema.array(
                    items = Schema.string(),
                    description = "List of specific mistakes caught with fix and brief reason, e.g. \"Grammar: 'Pakistan have' -> 'Pakistan has' (singular country takes 'has').\". Empty list if no mistakes."
                ),
                "improvements" to Schema.array(
                    items = Schema.string(),
                    description = "2 to 4 concrete improvement tips, vocabulary words, or good points to remember and insert into the answer."
                ),
                "englishFromUrdu" to Schema.string(
                    description = "Natural English translation of the student's Urdu/Roman Urdu/mixed input. Empty string if input was purely English."
                ),
                "sourceLanguage" to Schema.enumeration(
                    values = listOf("EN", "UR", "MIXED"),
                    description = "Detected language of the student's message."
                ),
                "score" to Schema.integer(
                    description = "Score from 0 to 10 evaluating English clarity, accuracy, and interview readiness when the student gave an answer. Use -1 if no answer was graded yet."
                ),
                "sourceLabel" to Schema.string(
                    description = "Short 2-4 word label for the response context, e.g. 'Teacher Feedback', 'Pakistan Topic Brief', 'Best Answer Guide', 'Saved Bank Review'."
                ),
                "suggestedTopic" to Schema.string(
                    description = "Short 1-3 word topic tag such as 'Pakistan', 'Career', 'Social Media', 'Daily English', or 'Current Affairs'."
                ),
            ),
            optionalProperties = listOf(
                "nextQuestion",
                "correctedVersion",
                "mistakes",
                "improvements",
                "englishFromUrdu",
                "score",
                "sourceLabel",
                "suggestedTopic",
            )
        )
    }

    private fun buildCoachingConfig(level: ThinkingLevel, includeMaxTokens: Boolean) =
        generationConfig {
            responseMimeType = "application/json"
            responseSchema = coachingSchema
            if (includeMaxTokens) {
                maxOutputTokens = 4096
            }
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }

    private val systemPromptContent: Content by lazy {
        content { text(INSTRUCTOR_SYSTEM_PROMPT.trimIndent()) }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildCoachingConfig(ThinkingLevel.LOW, includeMaxTokens = true),
            systemInstruction = systemPromptContent,
        )
    }

    private val deepThinkingModel: GenerativeModel by lazy {
        // High thinking uses ThinkingLevel.HIGH without maxOutputTokens to avoid premature truncation.
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildCoachingConfig(ThinkingLevel.HIGH, includeMaxTokens = false),
            systemInstruction = systemPromptContent,
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildCoachingConfig(ThinkingLevel.MINIMAL, includeMaxTokens = true),
            systemInstruction = systemPromptContent,
        )
    }

    private val audioTranscriptionModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        primaryTimeoutMs: Long,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(primaryTimeoutMs) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${primaryTimeoutMs}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model transient error; falling back to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun coachTurn(
        userMessage: String,
        mode: BoardMode,
        topic: String,
        deepThinking: Boolean,
        history: List<ChatMessage>,
        activeQuestion: String,
        savedReferenceAnswer: String = "",
        onProgressHint: (String) -> Unit = {},
    ): CoachingResponse {
        val modelHistory = history.takeLast(12).map { msg ->
            val role = if (msg.parsedRole == MessageRole.USER) "user" else "model"
            content(role) {
                text(msg.text.take(2000))
            }
        }

        val prompt = buildTurnPrompt(
            userMessage = userMessage,
            mode = mode,
            topic = topic,
            activeQuestion = activeQuestion,
            savedReferenceAnswer = savedReferenceAnswer,
        )

        val selectedPrimary = if (deepThinking) deepThinkingModel else primaryModel
        val timeout = if (deepThinking) DEEP_THINK_TIMEOUT_MS else PRIMARY_TIMEOUT_MS

        onProgressHint(if (deepThinking) "Teacher is thinking deeply…" else "Teacher is reviewing your response…")

        val jsonText = runWithFallback(
            primary = selectedPrimary,
            primaryTimeoutMs = timeout,
            fallback = fallbackModel,
        ) { model ->
            val chat = model.startChat(history = modelHistory)
            val buffer = StringBuilder()
            var emittedThinking = false
            chat.sendMessageStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    if (!emittedThinking) {
                        emittedThinking = true
                        onProgressHint("Preparing corrections & guidance…")
                    }
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("The teacher returned an empty response. Please try again.")
        }

        return parseCoachingJson(jsonText, topic, activeQuestion)
    }

    suspend fun transcribeAudio(
        audioBytes: ByteArray,
        mimeType: String = "audio/mp4",
    ): String {
        require(audioBytes.isNotEmpty()) { "No audio was captured." }
        val prompt = content {
            inlineData(audioBytes, mimeType)
            text(
                "Transcribe this spoken audio accurately. The speaker may speak English, Urdu, or a natural mix of Urdu and English. " +
                    "Return ONLY the clean transcript text with proper punctuation, no extra commentary."
            )
        }
        val response = withTimeout(AUDIO_TIMEOUT_MS) {
            audioTranscriptionModel.generateContent(prompt)
        }
        return response.text?.trim().orEmpty()
    }

    private fun buildTurnPrompt(
        userMessage: String,
        mode: BoardMode,
        topic: String,
        activeQuestion: String,
        savedReferenceAnswer: String,
    ): String {
        val sb = StringBuilder()
        sb.appendLine("ACTIVE_MODE: ${mode.name} (${mode.label})")
        sb.appendLine("CURRENT_TOPIC: ${topic.ifBlank { "General English Interview" }}")
        if (activeQuestion.isNotBlank()) {
            sb.appendLine("CURRENT_QUESTION_BEING_PRACTICED: $activeQuestion")
        }
        if (savedReferenceAnswer.isNotBlank()) {
            sb.appendLine("STUDENT_SAVED_REFERENCE_ANSWER: $savedReferenceAnswer")
        }
        sb.appendLine("STUDENT_MESSAGE:")
        sb.appendLine(userMessage.trim())
        sb.appendLine()
        when (mode) {
            BoardMode.INTERVIEW -> sb.appendLine(
                "Act as an encouraging English interview teacher. " +
                    "If the student just gave a topic or said 'ask me', start by asking the first natural interview question on that topic (score = -1). " +
                    "If the student answered a question, carefully extract ALL grammar/phrasing/content mistakes with short 'why' explanations, provide a polished natural English answer, share 2-4 improvements/points to remember, give a score 0-10, and ask the next interview question."
            )
            BoardMode.RESEARCH -> sb.appendLine(
                "Act as a knowledgeable teacher giving a well-structured briefing on the student's topic. " +
                    "Cover key facts, background, current context, and 3-4 essential points/vocabulary words to insert in an interview. " +
                    "Then ask a thoughtful starter interview question in nextQuestion and end reply with it so the student can immediately practice. Set score = -1 unless they answered a question."
            )
            BoardMode.COACH_ANSWER -> sb.appendLine(
                "The student either gave you a question (from an interview, social media, or personal interest) asking for the best answer, OR gave you an Urdu/rough idea to convert into natural English. " +
                    "Provide the exact best natural English answer in correctedVersion, translate any Urdu in englishFromUrdu, list mistakes if they tried drafting an answer, explain good things to keep in mind and weave into the answer in improvements, and set relatedQuestion to the clean English question so they can save this Q&A pair!"
            )
            BoardMode.SAVED_QUIZ -> sb.appendLine(
                "The student is practicing a question they previously saved in their Q&A bank. " +
                    "Grade their answer carefully as their teacher: list every mistake (grammar, tense, missing key points), compare fairly against their saved reference answer, give the upgraded answer in correctedVersion, share key improvements, and assign a score from 0 to 10. Keep nextQuestion empty so the app advances to the next saved question smoothly."
            )
        }
        return sb.toString()
    }

    internal fun parseCoachingJson(
        rawJson: String,
        fallbackTopic: String,
        fallbackQuestion: String,
    ): CoachingResponse {
        return try {
            val json = JSONObject(rawJson)
            val reply = json.optString("reply").trim().ifBlank {
                "Let's keep practicing together! Share your answer when you're ready."
            }
            val relatedQuestion = json.optString("relatedQuestion").trim().ifBlank { fallbackQuestion }
            val nextQuestion = json.optString("nextQuestion").trim()
            val correctedVersion = json.optString("correctedVersion").trim()
            val mistakes = json.optJSONArray("mistakes").toStringList()
            val improvements = json.optJSONArray("improvements").toStringList()
            val englishFromUrdu = json.optString("englishFromUrdu").trim()
            val sourceLanguage = SourceLanguage.safeParse(json.optString("sourceLanguage"))
            val rawScore = if (json.has("score") && !json.isNull("score")) json.optInt("score", -1) else -1
            val score = if (rawScore in 0..10) rawScore else null
            val sourceLabel = json.optString("sourceLabel").trim()
            val suggestedTopic = json.optString("suggestedTopic").trim().ifBlank { fallbackTopic.ifBlank { "General" } }

            CoachingResponse(
                reply = reply,
                relatedQuestion = relatedQuestion,
                nextQuestion = nextQuestion,
                correctedVersion = correctedVersion,
                mistakes = mistakes,
                improvements = improvements,
                englishFromUrdu = englishFromUrdu,
                sourceLanguage = sourceLanguage,
                score = score,
                sourceLabel = sourceLabel,
                suggestedTopic = suggestedTopic,
            )
        } catch (e: Exception) {
            Log.w(TAG, "Falling back to plain text response after JSON parse error", e)
            CoachingResponse(
                reply = rawJson.trim().ifBlank {
                    "Let's continue practicing! Share your next answer when ready."
                },
                relatedQuestion = fallbackQuestion,
                nextQuestion = "",
                correctedVersion = "",
                mistakes = emptyList(),
                improvements = emptyList(),
                englishFromUrdu = "",
                sourceLanguage = SourceLanguage.EN,
                score = null,
                sourceLabel = "Teacher Note",
                suggestedTopic = fallbackTopic.ifBlank { "General" },
            )
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        val result = ArrayList<String>(length())
        for (i in 0 until length()) {
            val item = optString(i).trim()
            if (item.isNotEmpty()) result.add(item)
        }
        return result
    }
}
