package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class BoardMode(val label: String, val shortHint: String) {
    INTERVIEW("Interview Me", "I'll ask, listen & correct mistakes"),
    RESEARCH("Topic Brief", "Research a topic & prepare questions"),
    COACH_ANSWER("Best Answer", "Urdu or draft → ideal English answer"),
    SAVED_QUIZ("Saved Quiz", "Practice all your saved questions");

    companion object {
        fun safeParse(raw: String?): BoardMode =
            entries.firstOrNull { it.name == raw } ?: INTERVIEW
    }
}

enum class SourceLanguage(val label: String) {
    EN("English"),
    UR("Urdu"),
    MIXED("Urdu + English");

    companion object {
        fun safeParse(raw: String?): SourceLanguage =
            entries.firstOrNull { it.name == raw } ?: EN
    }
}

enum class MasteryLevel(val label: String) {
    NEW("New"),
    PRACTICING("Practicing"),
    MASTERED("Mastered");

    companion object {
        fun safeParse(raw: String?): MasteryLevel =
            entries.firstOrNull { it.name == raw } ?: NEW
    }
}

enum class MessageRole {
    USER,
    MODEL;

    companion object {
        fun safeParse(raw: String?): MessageRole =
            entries.firstOrNull { it.name == raw } ?: MODEL
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class QaItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val question: String = "",
    val answer: String = "",
    val topic: String = "General",
    val sourceLanguage: String = SourceLanguage.EN.name,
    val mastery: String = MasteryLevel.NEW.name,
    val originalDraft: String = "",
    val keyPoints: List<String> = emptyList(),
    val notes: String = "",
    val practiceCount: Long = 0L,
    val lastScore: Long? = null,
    val lastPracticedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedLanguage: SourceLanguage get() = SourceLanguage.safeParse(sourceLanguage)
    val parsedMastery: MasteryLevel get() = MasteryLevel.safeParse(mastery)
}

@Keep
@IgnoreExtraProperties
data class InterviewSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "Interview Practice",
    val topic: String = "General",
    val mode: String = BoardMode.INTERVIEW.name,
    val deepThinking: Boolean = false,
    val messageCount: Long = 0L,
    val mistakesCaught: Long = 0L,
    val avgScore: Double? = null,
    val lastPreview: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedMode: BoardMode get() = BoardMode.safeParse(mode)
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = MessageRole.MODEL.name,
    val text: String = "",
    val relatedQuestion: String = "",
    val correctedVersion: String = "",
    val mistakes: List<String> = emptyList(),
    val improvements: List<String> = emptyList(),
    val score: Long? = null,
    val englishFromUrdu: String = "",
    val sourceLabel: String = "",
    val savedToBank: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    val parsedRole: MessageRole get() = MessageRole.safeParse(role)
}

data class CoachingResponse(
    val reply: String,
    val relatedQuestion: String,
    val nextQuestion: String,
    val correctedVersion: String,
    val mistakes: List<String>,
    val improvements: List<String>,
    val englishFromUrdu: String,
    val sourceLanguage: SourceLanguage,
    val score: Int?,
    val sourceLabel: String,
    val suggestedTopic: String,
    val groundedSources: List<String> = emptyList(),
)
