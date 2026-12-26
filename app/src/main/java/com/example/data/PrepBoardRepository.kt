package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class PrepBoardRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    private fun requireUserId(expectedUid: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to sync your interview data.")
        if (expectedUid != null && uid != expectedUid) {
            throw IllegalStateException("Active account changed; please reopen the screen.")
        }
        return uid
    }

    private fun qaCollection(uid: String) =
        db.collection("users").document(uid).collection("qa_items")

    private fun sessionsCollection(uid: String) =
        db.collection("users").document(uid).collection("sessions")

    private fun messagesCollection(uid: String, sessionId: String) =
        sessionsCollection(uid).document(sessionId).collection("messages")

    fun observeQaItems(userId: String): Flow<List<QaItem>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/qa_items"
        emitAll(
            qaCollection(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        QaItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSessions(userId: String): Flow<List<InterviewSession>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/sessions"
        emitAll(
            sessionsCollection(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        InterviewSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(userId: String, sessionId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId(userId)
        require(sessionId.isNotBlank()) { "Session ID must not be blank" }
        val path = "users/$uid/sessions/$sessionId/messages"
        emitAll(
            messagesCollection(uid, sessionId)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveQaItem(
        userId: String,
        question: String,
        answer: String,
        topic: String,
        sourceLanguage: SourceLanguage,
        mastery: MasteryLevel = MasteryLevel.NEW,
        originalDraft: String = "",
        keyPoints: List<String> = emptyList(),
        notes: String = "",
    ): Result<String> {
        var path = "users/$userId/qa_items"
        return try {
            val uid = requireUserId(userId)
            val cleanQuestion = question.trim().take(1500)
            require(cleanQuestion.length >= 2) { "Question must be at least 2 characters." }
            val cleanAnswer = answer.trim().take(6000)
            val cleanTopic = topic.trim().ifBlank { "General" }.take(80)
            val cleanDraft = originalDraft.trim().take(3000)
            val cleanNotes = notes.trim().take(1000)
            val cleanPoints = keyPoints.map { it.trim().take(240) }.filter { it.isNotEmpty() }.take(12)

            val docRef = qaCollection(uid).document()
            path = docRef.path
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "question" to cleanQuestion,
                "answer" to cleanAnswer,
                "topic" to cleanTopic,
                "sourceLanguage" to sourceLanguage.name,
                "mastery" to mastery.name,
                "practiceCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (cleanDraft.isNotEmpty()) payload["originalDraft"] = cleanDraft
            if (cleanPoints.isNotEmpty()) payload["keyPoints"] = cleanPoints
            if (cleanNotes.isNotEmpty()) payload["notes"] = cleanNotes

            @Suppress("UNCHECKED_CAST")
            val nonNullPayload = payload.filterValues { it != null } as Map<String, Any>
            docRef.set(nonNullPayload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateQaItem(
        userId: String,
        itemId: String,
        question: String,
        answer: String,
        topic: String,
        sourceLanguage: SourceLanguage,
        mastery: MasteryLevel,
        notes: String,
    ): Result<Unit> {
        var path = "users/$userId/qa_items/$itemId"
        return try {
            val uid = requireUserId(userId)
            require(itemId.isNotBlank()) { "Item ID is required." }
            val cleanQuestion = question.trim().take(1500)
            require(cleanQuestion.length >= 2) { "Question must be at least 2 characters." }
            val docRef = qaCollection(uid).document(itemId)
            path = docRef.path
            val updates = mapOf(
                "question" to cleanQuestion,
                "answer" to answer.trim().take(6000),
                "topic" to topic.trim().ifBlank { "General" }.take(80),
                "sourceLanguage" to sourceLanguage.name,
                "mastery" to mastery.name,
                "notes" to notes.trim().take(1000),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateQaMastery(
        userId: String,
        itemId: String,
        mastery: MasteryLevel,
    ): Result<Unit> {
        val path = "users/$userId/qa_items/$itemId"
        return try {
            val uid = requireUserId(userId)
            require(itemId.isNotBlank())
            qaCollection(uid).document(itemId).update(
                mapOf(
                    "mastery" to mastery.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordQaPractice(
        userId: String,
        itemId: String,
        score: Int?,
    ): Result<Unit> {
        val path = "users/$userId/qa_items/$itemId"
        return try {
            val uid = requireUserId(userId)
            require(itemId.isNotBlank())
            val updates = mutableMapOf<String, Any>(
                "practiceCount" to FieldValue.increment(1L),
                "lastPracticedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (score != null) {
                val clamped = score.coerceIn(0, 10)
                updates["lastScore"] = clamped.toLong()
                if (clamped >= 8) {
                    updates["mastery"] = MasteryLevel.MASTERED.name
                } else {
                    updates["mastery"] = MasteryLevel.PRACTICING.name
                }
            }
            qaCollection(uid).document(itemId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteQaItem(userId: String, itemId: String): Result<Unit> {
        val path = "users/$userId/qa_items/$itemId"
        return try {
            val uid = requireUserId(userId)
            require(itemId.isNotBlank())
            qaCollection(uid).document(itemId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun createSession(
        userId: String,
        title: String,
        topic: String,
        mode: BoardMode,
        deepThinking: Boolean,
    ): Result<String> {
        var path = "users/$userId/sessions"
        return try {
            val uid = requireUserId(userId)
            val docRef = sessionsCollection(uid).document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to title.trim().ifBlank { "Interview Practice" }.take(120),
                "topic" to topic.trim().ifBlank { "General" }.take(100),
                "mode" to mode.name,
                "deepThinking" to deepThinking,
                "messageCount" to 0L,
                "mistakesCaught" to 0L,
                "lastPreview" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun appendMessage(
        userId: String,
        sessionId: String,
        role: MessageRole,
        text: String,
        relatedQuestion: String = "",
        correctedVersion: String = "",
        mistakes: List<String> = emptyList(),
        improvements: List<String> = emptyList(),
        score: Int? = null,
        englishFromUrdu: String = "",
        sourceLabel: String = "",
    ): Result<String> {
        var path = "users/$userId/sessions/$sessionId/messages"
        return try {
            val uid = requireUserId(userId)
            require(sessionId.isNotBlank())
            val cleanText = text.trim().ifBlank { "…" }.take(16000)
            val msgRef = messagesCollection(uid, sessionId).document()
            path = msgRef.path
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "role" to role.name,
                "text" to cleanText,
                "savedToBank" to false,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            if (relatedQuestion.isNotBlank()) {
                payload["relatedQuestion"] = relatedQuestion.trim().take(1500)
            }
            if (correctedVersion.isNotBlank()) {
                payload["correctedVersion"] = correctedVersion.trim().take(6000)
            }
            val cleanMistakes = mistakes.map { it.trim().take(320) }.filter { it.isNotEmpty() }.take(15)
            if (cleanMistakes.isNotEmpty()) {
                payload["mistakes"] = cleanMistakes
            }
            val cleanImprovements = improvements.map { it.trim().take(320) }.filter { it.isNotEmpty() }.take(12)
            if (cleanImprovements.isNotEmpty()) {
                payload["improvements"] = cleanImprovements
            }
            if (score != null) {
                payload["score"] = score.coerceIn(0, 10).toLong()
            }
            if (englishFromUrdu.isNotBlank()) {
                payload["englishFromUrdu"] = englishFromUrdu.trim().take(4000)
            }
            if (sourceLabel.isNotBlank()) {
                payload["sourceLabel"] = sourceLabel.trim().take(200)
            }

            @Suppress("UNCHECKED_CAST")
            val nonNullPayload = payload.filterValues { it != null } as Map<String, Any>
            msgRef.set(nonNullPayload).await()
            Result.success(msgRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSessionMetadata(
        userId: String,
        sessionId: String,
        topic: String? = null,
        title: String? = null,
        mode: BoardMode? = null,
        deepThinking: Boolean? = null,
        addedMessages: Long = 1L,
        addedMistakes: Long = 0L,
        avgScore: Double? = null,
        lastPreview: String? = null,
    ): Result<Unit> {
        val path = "users/$userId/sessions/$sessionId"
        return try {
            val uid = requireUserId(userId)
            require(sessionId.isNotBlank())
            val updates = mutableMapOf<String, Any>(
                "messageCount" to FieldValue.increment(addedMessages.coerceAtLeast(0L)),
                "mistakesCaught" to FieldValue.increment(addedMistakes.coerceAtLeast(0L)),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (!topic.isNullOrBlank()) updates["topic"] = topic.trim().take(100)
            if (!title.isNullOrBlank()) updates["title"] = title.trim().take(120)
            if (mode != null) updates["mode"] = mode.name
            if (deepThinking != null) updates["deepThinking"] = deepThinking
            if (avgScore != null) updates["avgScore"] = avgScore.coerceIn(0.0, 10.0)
            if (lastPreview != null) updates["lastPreview"] = lastPreview.trim().take(240)
            sessionsCollection(uid).document(sessionId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markMessageSavedToBank(
        userId: String,
        sessionId: String,
        messageId: String,
    ): Result<Unit> {
        val path = "users/$userId/sessions/$sessionId/messages/$messageId"
        return try {
            val uid = requireUserId(userId)
            require(sessionId.isNotBlank() && messageId.isNotBlank())
            messagesCollection(uid, sessionId).document(messageId).update(
                mapOf("savedToBank" to true)
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSession(userId: String, sessionId: String): Result<Unit> {
        val path = "users/$userId/sessions/$sessionId"
        return try {
            val uid = requireUserId(userId)
            require(sessionId.isNotBlank())
            val msgs = messagesCollection(uid, sessionId).get().await()
            msgs.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            sessionsCollection(uid).document(sessionId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
