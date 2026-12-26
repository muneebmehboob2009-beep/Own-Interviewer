package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BoardMode
import com.example.data.ChatMessage
import com.example.data.InterviewAiService
import com.example.data.InterviewSession
import com.example.data.MasteryLevel
import com.example.data.MessageRole
import com.example.data.PrepBoardRepository
import com.example.data.QaItem
import com.example.data.SourceLanguage
import com.example.data.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "PrepBoardVM"
private const val STOP_TIMEOUT_MS = 5000L

data class ChatBoardUiState(
    val activeSessionId: String? = null,
    val mode: BoardMode = BoardMode.INTERVIEW,
    val topic: String = "Pakistan",
    val deepThinking: Boolean = false,
    val isSending: Boolean = false,
    val isTranscribing: Boolean = false,
    val progressHint: String = "",
    val errorBanner: String? = null,
    val lastFailedMessage: String? = null,
    val snackbarMessage: String? = null,
    val activeQuestion: String = "",
    val quizQueue: List<QaItem> = emptyList(),
    val quizIndex: Int = 0,
    val draftText: String = "",
    val lastCoachingReply: String? = null,
)

class PrepBoardViewModel(
    private val repository: PrepBoardRepository,
    private val aiService: InterviewAiService,
    val currentUserId: String,
) : ViewModel() {

    private val _boardState = MutableStateFlow(ChatBoardUiState())
    val boardState: StateFlow<ChatBoardUiState> = _boardState.asStateFlow()

    private val _activeSessionId = MutableStateFlow<String?>(null)
    private val _historyDetailSessionId = MutableStateFlow<String?>(null)

    val qaItemsState: StateFlow<UiState<List<QaItem>>> = repository.observeQaItems(currentUserId)
        .map<List<QaItem>, UiState<List<QaItem>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val rootError = fsError ?: error
            Log.w(TAG, "Error observing Q&A items", rootError)
            emit(UiState.Error(rootError.message ?: "Could not load your Q&A bank."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    val sessionsState: StateFlow<UiState<List<InterviewSession>>> =
        repository.observeSessions(currentUserId)
            .map<List<InterviewSession>, UiState<List<InterviewSession>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val rootError = fsError ?: error
                Log.w(TAG, "Error observing sessions", rootError)
                emit(UiState.Error(rootError.message ?: "Could not load your interview history."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading,
            )

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeMessagesState: StateFlow<List<ChatMessage>> = _activeSessionId
        .flatMapLatest { sessionId ->
            if (sessionId.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                repository.observeMessages(currentUserId, sessionId)
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        Log.w(TAG, "Error observing session messages", fsError ?: error)
                        emit(emptyList())
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyList(),
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val historyDetailMessagesState: StateFlow<List<ChatMessage>> = _historyDetailSessionId
        .flatMapLatest { sessionId ->
            if (sessionId.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                repository.observeMessages(currentUserId, sessionId)
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        Log.w(TAG, "Error observing detail messages", fsError ?: error)
                        emit(emptyList())
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyList(),
        )

    fun setMode(mode: BoardMode) {
        _boardState.update { it.copy(mode = mode, errorBanner = null) }
    }

    fun setTopic(topic: String) {
        _boardState.update { it.copy(topic = topic.take(80)) }
    }

    fun toggleDeepThinking() {
        _boardState.update { it.copy(deepThinking = !it.deepThinking) }
    }

    fun updateDraft(text: String) {
        _boardState.update { it.copy(draftText = text) }
    }

    fun dismissError() {
        _boardState.update { it.copy(errorBanner = null, lastFailedMessage = null) }
    }

    fun retryLastMessage() {
        val last = _boardState.value.lastFailedMessage ?: return
        _boardState.update { it.copy(errorBanner = null, lastFailedMessage = null) }
        sendMessage(last)
    }

    fun consumeSnackbar() {
        _boardState.update { it.copy(snackbarMessage = null) }
    }

    fun selectHistoryDetail(sessionId: String?) {
        _historyDetailSessionId.value = sessionId
    }

    fun startNewSession(mode: BoardMode = _boardState.value.mode, topic: String = _boardState.value.topic) {
        _activeSessionId.value = null
        _boardState.update {
            it.copy(
                activeSessionId = null,
                mode = mode,
                topic = topic.ifBlank { "Pakistan" },
                activeQuestion = "",
                quizQueue = emptyList(),
                quizIndex = 0,
                errorBanner = null,
                lastCoachingReply = null,
                progressHint = "",
            )
        }
    }

    fun resumeSession(session: InterviewSession) {
        _activeSessionId.value = session.id
        _boardState.update {
            it.copy(
                activeSessionId = session.id,
                mode = session.parsedMode,
                topic = session.topic,
                deepThinking = session.deepThinking,
                quizQueue = emptyList(),
                quizIndex = 0,
                errorBanner = null,
            )
        }
    }

    fun startSavedQuiz(items: List<QaItem>) {
        if (items.isEmpty()) {
            _boardState.update {
                it.copy(snackbarMessage = "Save at least one Q&A pair first to start your quiz.")
            }
            return
        }
        val first = items.first()
        viewModelScope.launch {
            _boardState.update {
                it.copy(
                    isSending = true,
                    progressHint = "Opening your saved Q&A quiz…",
                    errorBanner = null,
                    mode = BoardMode.SAVED_QUIZ,
                    topic = first.topic,
                    quizQueue = items,
                    quizIndex = 0,
                    activeQuestion = first.question,
                )
            }
            val sessionResult = repository.createSession(
                userId = currentUserId,
                title = "Saved Q&A Quiz (${items.size} Qs)",
                topic = first.topic,
                mode = BoardMode.SAVED_QUIZ,
                deepThinking = _boardState.value.deepThinking,
            )
            sessionResult.fold(
                onSuccess = { sessionId ->
                    _activeSessionId.value = sessionId
                    val intro = "Welcome back! As your teacher, I'll quiz you through all ${items.size} saved " +
                        "questions one by one. Answer in natural English (or Urdu if you need help translating). " +
                        "Ready?\n\nQuestion 1 of ${items.size} (${first.topic}):\n\"${first.question}\""
                    repository.appendMessage(
                        userId = currentUserId,
                        sessionId = sessionId,
                        role = MessageRole.MODEL,
                        text = intro,
                        relatedQuestion = first.question,
                        sourceLabel = "Saved Bank Quiz",
                    )
                    repository.updateSessionMetadata(
                        userId = currentUserId,
                        sessionId = sessionId,
                        addedMessages = 1L,
                        lastPreview = first.question,
                    )
                    _boardState.update {
                        it.copy(
                            activeSessionId = sessionId,
                            isSending = false,
                            progressHint = "",
                            lastCoachingReply = "Question 1 of ${items.size}. ${first.question}",
                        )
                    }
                },
                onFailure = { e ->
                    _boardState.update {
                        it.copy(
                            isSending = false,
                            progressHint = "",
                            errorBanner = e.message ?: "Failed to start saved quiz.",
                        )
                    }
                }
            )
        }
    }

    fun sendMessage(
        rawText: String,
        overrideMode: BoardMode? = null,
        overrideTopic: String? = null,
        onReplyReady: ((String) -> Unit)? = null,
    ) {
        val text = rawText.trim()
        if (text.isEmpty() || _boardState.value.isSending) return

        val stateSnapshot = _boardState.value
        val activeMode = overrideMode ?: stateSnapshot.mode
        val activeTopic = (overrideTopic ?: stateSnapshot.topic).trim().ifBlank { "General" }
        val isQuiz = activeMode == BoardMode.SAVED_QUIZ && stateSnapshot.quizQueue.isNotEmpty()
        val currentQuizItem = if (isQuiz) {
            stateSnapshot.quizQueue.getOrNull(stateSnapshot.quizIndex)
        } else {
            null
        }
        val historySnapshot = activeMessagesState.value

        viewModelScope.launch {
            _boardState.update {
                it.copy(
                    draftText = "",
                    mode = activeMode,
                    topic = activeTopic,
                    isSending = true,
                    progressHint = "Sending to your teacher…",
                    errorBanner = null,
                )
            }

            // Ensure session exists
            val sessionId = _activeSessionId.value ?: run {
                val title = when (activeMode) {
                    BoardMode.RESEARCH -> "$activeTopic Briefing"
                    BoardMode.COACH_ANSWER -> "Best Answer · $activeTopic"
                    BoardMode.SAVED_QUIZ -> "Saved Q&A Quiz"
                    BoardMode.INTERVIEW -> "$activeTopic Interview"
                }
                val created = repository.createSession(
                    userId = currentUserId,
                    title = title,
                    topic = activeTopic,
                    mode = activeMode,
                    deepThinking = stateSnapshot.deepThinking,
                )
                created.getOrElse { err ->
                    _boardState.update {
                        it.copy(
                            isSending = false,
                            progressHint = "",
                            draftText = text,
                            errorBanner = err.message ?: "Could not start interview session.",
                        )
                    }
                    return@launch
                }.also { newId ->
                    _activeSessionId.value = newId
                    _boardState.update { it.copy(activeSessionId = newId) }
                }
            }

            // Save user turn first
            val userMsgRes = repository.appendMessage(
                userId = currentUserId,
                sessionId = sessionId,
                role = MessageRole.USER,
                text = text,
                relatedQuestion = currentQuizItem?.question ?: stateSnapshot.activeQuestion,
            )
            if (userMsgRes.isFailure) {
                _boardState.update {
                    it.copy(
                        isSending = false,
                        progressHint = "",
                        errorBanner = userMsgRes.exceptionOrNull()?.message ?: "Could not save your message.",
                    )
                }
                return@launch
            }

            try {
                val coaching = aiService.coachTurn(
                    userMessage = text,
                    mode = activeMode,
                    topic = activeTopic,
                    deepThinking = stateSnapshot.deepThinking,
                    history = historySnapshot,
                    activeQuestion = currentQuizItem?.question ?: stateSnapshot.activeQuestion,
                    savedReferenceAnswer = currentQuizItem?.answer.orEmpty(),
                    onProgressHint = { hint ->
                        _boardState.update { it.copy(progressHint = hint) }
                    },
                )

                val nextQuizIndex = if (isQuiz) stateSnapshot.quizIndex + 1 else stateSnapshot.quizIndex
                val nextQuizItem = if (isQuiz) stateSnapshot.quizQueue.getOrNull(nextQuizIndex) else null

                val finalReplyText = buildString {
                    append(coaching.reply.trim())
                    if (isQuiz) {
                        append("\n\n")
                        if (nextQuizItem != null) {
                            append(
                                "Next saved question (${nextQuizIndex + 1} of ${stateSnapshot.quizQueue.size}):\n" +
                                    "\"${nextQuizItem.question}\""
                            )
                        } else {
                            append(
                                "You finished all ${stateSnapshot.quizQueue.size} saved questions in this quiz! " +
                                    "Review your mistakes above, or save any improved answers to your Q&A Bank."
                            )
                        }
                    }
                }

                // Update quiz item mastery & practice count in Firestore
                if (currentQuizItem != null && currentQuizItem.id.isNotBlank()) {
                    repository.recordQaPractice(
                        userId = currentUserId,
                        itemId = currentQuizItem.id,
                        score = coaching.score,
                    )
                }

                val savedRelatedQ = coaching.relatedQuestion.ifBlank {
                    currentQuizItem?.question ?: stateSnapshot.activeQuestion
                }

                repository.appendMessage(
                    userId = currentUserId,
                    sessionId = sessionId,
                    role = MessageRole.MODEL,
                    text = finalReplyText,
                    relatedQuestion = savedRelatedQ,
                    correctedVersion = coaching.correctedVersion,
                    mistakes = coaching.mistakes,
                    improvements = coaching.improvements,
                    score = coaching.score,
                    englishFromUrdu = coaching.englishFromUrdu,
                    sourceLabel = coaching.sourceLabel,
                )

                // Compute running average score safely from existing messages + this turn
                val priorScores = historySnapshot.mapNotNull { it.score?.toDouble() }
                val allScores = if (coaching.score != null) priorScores + coaching.score.toDouble() else priorScores
                val runningAvg = if (allScores.isNotEmpty()) allScores.average() else null

                val resolvedTopic = coaching.suggestedTopic.ifBlank { activeTopic }
                repository.updateSessionMetadata(
                    userId = currentUserId,
                    sessionId = sessionId,
                    topic = resolvedTopic,
                    mode = activeMode,
                    deepThinking = stateSnapshot.deepThinking,
                    addedMessages = 2L,
                    addedMistakes = coaching.mistakes.size.toLong(),
                    avgScore = runningAvg,
                    lastPreview = finalReplyText.take(200),
                )

                val nextActiveQuestion = when {
                    isQuiz && nextQuizItem != null -> nextQuizItem.question
                    isQuiz -> ""
                    coaching.nextQuestion.isNotBlank() -> coaching.nextQuestion
                    else -> savedRelatedQ
                }

                val spokenSummary = buildString {
                    append(coaching.reply.trim())
                    if (isQuiz && nextQuizItem != null) {
                        append(" Next question: ")
                        append(nextQuizItem.question)
                    }
                }

                _boardState.update {
                    it.copy(
                        isSending = false,
                        progressHint = "",
                        topic = resolvedTopic,
                        activeQuestion = nextActiveQuestion,
                        quizIndex = if (isQuiz) nextQuizIndex else it.quizIndex,
                        lastCoachingReply = spokenSummary,
                    )
                }
                onReplyReady?.invoke(spokenSummary)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI coaching timed out", e)
                _boardState.update {
                    it.copy(
                        isSending = false,
                        progressHint = "",
                        lastFailedMessage = text,
                        errorBanner = "The teacher took too long to respond. Tap Retry to try again.",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI coaching failed", e)
                _boardState.update {
                    it.copy(
                        isSending = false,
                        progressHint = "",
                        lastFailedMessage = text,
                        errorBanner = e.localizedMessage ?: "Couldn't reach the interview coach right now.",
                    )
                }
            }
        }
    }

    fun transcribeAudio(
        audioBytes: ByteArray,
        autoSend: Boolean = false,
        onTranscribed: ((String) -> Unit)? = null,
        onReplyReady: ((String) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            _boardState.update {
                it.copy(isTranscribing = true, progressHint = "Listening & transcribing…", errorBanner = null)
            }
            try {
                val transcript = aiService.transcribeAudio(audioBytes, "audio/mp4")
                if (transcript.isBlank()) {
                    _boardState.update {
                        it.copy(
                            isTranscribing = false,
                            progressHint = "",
                            snackbarMessage = "Didn't catch any speech. Please try speaking closer to the mic.",
                        )
                    }
                    return@launch
                }
                _boardState.update {
                    it.copy(
                        isTranscribing = false,
                        progressHint = "",
                        draftText = if (autoSend) "" else listOf(it.draftText.trim(), transcript)
                            .filter { s -> s.isNotEmpty() }
                            .joinToString(" "),
                    )
                }
                onTranscribed?.invoke(transcript)
                if (autoSend) {
                    sendMessage(transcript, onReplyReady = onReplyReady)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Audio transcription timed out", e)
                _boardState.update {
                    it.copy(
                        isTranscribing = false,
                        progressHint = "",
                        errorBanner = "Voice transcription timed out. Please try again.",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Audio transcription failed", e)
                _boardState.update {
                    it.copy(
                        isTranscribing = false,
                        progressHint = "",
                        errorBanner = e.localizedMessage ?: "Voice transcription failed.",
                    )
                }
            }
        }
    }

    fun saveCoachingMessageToBank(
        message: ChatMessage,
        fallbackUserDraft: String = "",
        explicitSessionId: String? = null,
        explicitTopic: String? = null,
    ) {
        val sessionId = explicitSessionId ?: _activeSessionId.value
        val resolvedTopic = explicitTopic?.takeIf { it.isNotBlank() } ?: _boardState.value.topic
        val question = message.relatedQuestion.ifBlank {
            _boardState.value.activeQuestion.ifBlank { "Practice Question · $resolvedTopic" }
        }
        val answer = message.correctedVersion.ifBlank {
            message.englishFromUrdu.ifBlank { message.text }
        }
        val sourceLang = if (message.englishFromUrdu.isNotBlank()) SourceLanguage.MIXED else SourceLanguage.EN

        viewModelScope.launch {
            val result = repository.saveQaItem(
                userId = currentUserId,
                question = question,
                answer = answer,
                topic = resolvedTopic,
                sourceLanguage = sourceLang,
                mastery = if ((message.score ?: 0L) >= 8L) MasteryLevel.MASTERED else MasteryLevel.NEW,
                originalDraft = fallbackUserDraft,
                keyPoints = message.improvements,
                notes = if (message.mistakes.isNotEmpty()) {
                    "Watch out: ${message.mistakes.first()}"
                } else {
                    ""
                },
            )
            result.fold(
                onSuccess = {
                    if (!sessionId.isNullOrBlank() && message.id.isNotBlank()) {
                        repository.markMessageSavedToBank(currentUserId, sessionId, message.id)
                    }
                    _boardState.update { it.copy(snackbarMessage = "Saved to your Q&A Bank!") }
                },
                onFailure = { e ->
                    _boardState.update {
                        it.copy(errorBanner = e.message ?: "Failed to save Q&A item.")
                    }
                }
            )
        }
    }

    fun saveManualQaItem(
        existingId: String?,
        question: String,
        answer: String,
        topic: String,
        sourceLanguage: SourceLanguage,
        mastery: MasteryLevel,
        notes: String,
        onDone: () -> Unit,
    ) {
        viewModelScope.launch {
            val res = if (existingId.isNullOrBlank()) {
                repository.saveQaItem(
                    userId = currentUserId,
                    question = question,
                    answer = answer,
                    topic = topic,
                    sourceLanguage = sourceLanguage,
                    mastery = mastery,
                    notes = notes,
                ).map { Unit }
            } else {
                repository.updateQaItem(
                    userId = currentUserId,
                    itemId = existingId,
                    question = question,
                    answer = answer,
                    topic = topic,
                    sourceLanguage = sourceLanguage,
                    mastery = mastery,
                    notes = notes,
                )
            }
            res.fold(
                onSuccess = {
                    _boardState.update {
                        it.copy(
                            snackbarMessage = if (existingId.isNullOrBlank()) {
                                "Question added to your bank!"
                            } else {
                                "Question updated!"
                            }
                        )
                    }
                    onDone()
                },
                onFailure = { e ->
                    _boardState.update {
                        it.copy(errorBanner = e.message ?: "Could not save question.")
                    }
                }
            )
        }
    }

    fun cycleMastery(item: QaItem) {
        val next = when (item.parsedMastery) {
            MasteryLevel.NEW -> MasteryLevel.PRACTICING
            MasteryLevel.PRACTICING -> MasteryLevel.MASTERED
            MasteryLevel.MASTERED -> MasteryLevel.NEW
        }
        viewModelScope.launch {
            repository.updateQaMastery(currentUserId, item.id, next)
                .onFailure { e ->
                    _boardState.update { it.copy(errorBanner = e.message ?: "Could not update mastery.") }
                }
        }
    }

    fun deleteQaItem(item: QaItem) {
        viewModelScope.launch {
            repository.deleteQaItem(currentUserId, item.id)
                .onSuccess {
                    _boardState.update { it.copy(snackbarMessage = "Removed from Q&A Bank.") }
                }
                .onFailure { e ->
                    _boardState.update { it.copy(errorBanner = e.message ?: "Could not delete item.") }
                }
        }
    }

    fun deleteSession(session: InterviewSession) {
        viewModelScope.launch {
            repository.deleteSession(currentUserId, session.id)
                .onSuccess {
                    if (_activeSessionId.value == session.id) {
                        startNewSession()
                    }
                    if (_historyDetailSessionId.value == session.id) {
                        _historyDetailSessionId.value = null
                    }
                    _boardState.update { it.copy(snackbarMessage = "Session deleted.") }
                }
                .onFailure { e ->
                    _boardState.update { it.copy(errorBanner = e.message ?: "Could not delete session.") }
                }
        }
    }
}
