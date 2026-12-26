package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Topic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.BoardMode
import com.example.data.ChatMessage
import com.example.data.MessageRole
import com.example.data.QaItem
import com.example.data.VoiceAssistant
import com.example.ui.ChatBoardUiState
import com.example.ui.components.ModeSelectorStrip
import com.example.ui.components.StarterWelcomePanel
import com.example.ui.components.TeacherMessageCard
import com.example.ui.components.UserMessageBubble
import com.example.ui.components.VoicePracticeSheet

@Composable
fun InterviewScreen(
    boardState: ChatBoardUiState,
    messages: List<ChatMessage>,
    savedItems: List<QaItem>,
    voiceAssistant: VoiceAssistant,
    onSelectMode: (BoardMode) -> Unit,
    onTopicChange: (String) -> Unit,
    onToggleDeepThinking: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSend: (String, BoardMode?, String?, ((String) -> Unit)?) -> Unit,
    onSaveMessageToBank: (ChatMessage, String) -> Unit,
    onStartNewChat: () -> Unit,
    onStartSavedQuiz: () -> Unit,
    onTranscribeAudio: (ByteArray, Boolean) -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onShowMicMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val isSpeaking by voiceAssistant.isSpeaking.collectAsState()
    val speakingMsgId by voiceAssistant.speakingMessageId.collectAsState()
    val isRecording by voiceAssistant.isRecording.collectAsState()

    var showTopicDialog by remember { mutableStateOf(false) }
    var showVoiceSheet by remember { mutableStateOf(false) }
    var pendingAutoSendVoice by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val started = voiceAssistant.startRecording()
            if (!started) {
                onShowMicMessage("Could not open microphone on this device.")
            }
        } else {
            onShowMicMessage(context.getString(R.string.mic_permission_needed))
        }
    }

    fun startOrStopRecording(autoSend: Boolean) {
        if (isRecording) {
            val bytes = voiceAssistant.stopRecordingAndReadBytes()
            if (bytes != null && bytes.isNotEmpty()) {
                onTranscribeAudio(bytes, pendingAutoSendVoice)
            } else {
                onShowMicMessage("Recording was too short. Please try again.")
            }
            return
        }
        pendingAutoSendVoice = autoSend
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            if (!voiceAssistant.startRecording()) {
                onShowMicMessage("Could not start microphone recording.")
            }
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(messages.size, boardState.isSending) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex + if (boardState.isSending) 1 else 0)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 820.dp),
        ) {
            // Compact context bar: Topic pill + Deep Think toggle + Voice + New chat
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(100.dp))
                        .clickable { showTopicDialog = true }
                        .testTag("topic_selector_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Topic,
                            contentDescription = "Change interview topic",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = boardState.topic.ifBlank { "General" },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Deep Think toggle chip
                Surface(
                    color = if (boardState.deepThinking) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .border(
                            1.dp,
                            if (boardState.deepThinking) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline,
                            RoundedCornerShape(100.dp),
                        )
                        .clickable { onToggleDeepThinking() }
                        .testTag("deep_think_toggle"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Psychology,
                            contentDescription = "Toggle deep thinking mode",
                            tint = if (boardState.deepThinking) {
                                MaterialTheme.colorScheme.onSecondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Think",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (boardState.deepThinking) {
                                MaterialTheme.colorScheme.onSecondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }

                IconButton(
                    onClick = { showVoiceSheet = true },
                    modifier = Modifier.testTag("open_voice_mode_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.GraphicEq,
                        contentDescription = "Open voice practice",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }

                IconButton(
                    onClick = onStartNewChat,
                    modifier = Modifier.testTag("new_chat_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddComment,
                        contentDescription = stringResource(R.string.new_session),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Mode strip
            ModeSelectorStrip(
                selectedMode = boardState.mode,
                onSelectMode = { mode ->
                    if (mode == BoardMode.SAVED_QUIZ && boardState.quizQueue.isEmpty() && savedItems.isNotEmpty()) {
                        onStartSavedQuiz()
                    } else {
                        onSelectMode(mode)
                    }
                },
            )

            Spacer(Modifier.height(6.dp))

            // Error banner
            AnimatedVisibility(visible = boardState.errorBanner != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = boardState.errorBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        if (boardState.lastFailedMessage != null) {
                            TextButton(
                                onClick = onRetry,
                                modifier = Modifier.testTag("retry_last_message_button"),
                            ) {
                                Text(
                                    text = "Retry",
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                        IconButton(onClick = onDismissError) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Dismiss error",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            // Saved quiz progress strip
            if (boardState.mode == BoardMode.SAVED_QUIZ && boardState.quizQueue.isNotEmpty()) {
                val total = boardState.quizQueue.size
                val current = (boardState.quizIndex + 1).coerceAtMost(total)
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Saved Q&A Quiz · Question $current of $total",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = if (boardState.quizIndex >= total) "Complete!" else "In progress",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }

            // Scrollable chat thread
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (messages.isEmpty()) {
                    item(key = "welcome_panel") {
                        StarterWelcomePanel(
                            savedCount = savedItems.size,
                            onStarterClick = { starter ->
                                onSend(starter.message, starter.mode, starter.topic, null)
                            },
                            onQuizSavedClick = onStartSavedQuiz,
                        )
                    }
                } else {
                    itemsIndexed(
                        items = messages,
                        key = { idx, msg -> msg.id.ifBlank { "msg_$idx" } },
                    ) { index, message ->
                        if (message.parsedRole == MessageRole.USER) {
                            UserMessageBubble(message = message)
                        } else {
                            val previousUserText = messages
                                .take(index)
                                .lastOrNull { it.parsedRole == MessageRole.USER }
                                ?.text.orEmpty()
                            TeacherMessageCard(
                                message = message,
                                isSpeakingThis = isSpeaking && speakingMsgId == message.id,
                                onToggleSpeak = {
                                    val speakable = buildString {
                                        append(message.text)
                                        if (message.correctedVersion.isNotBlank()) {
                                            append(". Better way to say it: ")
                                            append(message.correctedVersion)
                                        }
                                    }
                                    voiceAssistant.speak(speakable, message.id)
                                },
                                onSaveToBank = { onSaveMessageToBank(message, previousUserText) },
                            )
                        }
                    }
                }

                if (boardState.isSending || boardState.isTranscribing) {
                    item(key = "thinking_indicator") {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(18.dp),
                                )
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = boardState.progressHint.ifBlank { "Teacher is thinking…" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Input Composer
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Mic button
                    IconButton(
                        onClick = { startOrStopRecording(autoSend = false) },
                        enabled = !boardState.isSending && !boardState.isTranscribing,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (isRecording) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                }
                            )
                            .testTag("mic_input_button"),
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Outlined.Stop else Icons.Outlined.Mic,
                            contentDescription = if (isRecording) "Stop recording" else "Speak answer or Urdu thought",
                            tint = if (isRecording) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }

                    val hintRes = when (boardState.mode) {
                        BoardMode.INTERVIEW -> R.string.composer_hint_interview
                        BoardMode.RESEARCH -> R.string.composer_hint_research
                        BoardMode.COACH_ANSWER -> R.string.composer_hint_coach
                        BoardMode.SAVED_QUIZ -> R.string.composer_hint_quiz
                    }

                    OutlinedTextField(
                        value = boardState.draftText,
                        onValueChange = onDraftChange,
                        placeholder = {
                            Text(
                                text = if (isRecording) "Listening… tap stop" else stringResource(hintRes),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        maxLines = 4,
                        shape = RoundedCornerShape(18.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (boardState.draftText.isNotBlank() && !boardState.isSending) {
                                    onSend(boardState.draftText, null, null, null)
                                }
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_input_field"),
                    )

                    val canSend = boardState.draftText.isNotBlank() && !boardState.isSending && !isRecording
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (canSend) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                }
                            )
                            .clickable(enabled = canSend) {
                                onSend(boardState.draftText, null, null, null)
                            }
                            .testTag("send_message_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send message",
                            tint = if (canSend) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }

    if (showTopicDialog) {
        TopicPickerDialog(
            currentTopic = boardState.topic,
            onDismiss = { showTopicDialog = false },
            onConfirm = { newTopic ->
                onTopicChange(newTopic)
                showTopicDialog = false
            },
        )
    }

    if (showVoiceSheet) {
        VoicePracticeSheet(
            activeQuestion = boardState.activeQuestion,
            lastTeacherReply = boardState.lastCoachingReply,
            isRecording = isRecording,
            isSpeaking = isSpeaking,
            isBusy = boardState.isSending || boardState.isTranscribing,
            statusText = boardState.progressHint,
            onMicToggle = { startOrStopRecording(autoSend = true) },
            onRepeatQuestion = {
                val textToSpeak = boardState.activeQuestion.ifBlank {
                    boardState.lastCoachingReply
                        ?: "Hello! I am your English interview teacher. Please tell me a topic or answer my question."
                }
                voiceAssistant.speak(textToSpeak, "voice_sheet")
            },
            onDismiss = {
                if (isRecording) voiceAssistant.stopAndDiscardRecording()
                voiceAssistant.stopSpeaking()
                showVoiceSheet = false
            },
        )
    }
}

@Composable
private fun TopicPickerDialog(
    currentTopic: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var topicInput by remember(currentTopic) { mutableStateOf(currentTopic) }
    val suggestions = listOf(
        "Pakistan",
        "Current Affairs",
        "Career & Strengths",
        "Social Media",
        "English Grammar",
        "Technology & AI",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Interview Topic",
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Tell your teacher what topic to research and ask interview questions about.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = topicInput,
                    onValueChange = { topicInput = it.take(80) },
                    label = { Text("Topic name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("topic_dialog_input"),
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    suggestions.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { suggestion ->
                                Surface(
                                    color = if (topicInput.equals(suggestion, ignoreCase = true)) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    shape = RoundedCornerShape(100.dp),
                                    modifier = Modifier
                                        .clickable { topicInput = suggestion },
                                ) {
                                    Text(
                                        text = suggestion,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(topicInput.trim().ifBlank { "General" }) },
                modifier = Modifier.testTag("topic_dialog_save_button"),
            ) {
                Text("Use Topic")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
