package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.BoardMode
import com.example.data.InterviewAiService
import com.example.data.MasteryLevel
import com.example.data.PrepBoardRepository
import com.example.data.QaItem
import com.example.data.UiState
import com.example.data.VoiceAssistant
import com.example.data.configureAppCheck
import com.example.ui.AuthScreen
import com.example.ui.PrepBoardViewModel
import com.example.ui.screens.BankScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.InterviewScreen
import com.example.ui.screens.ProfileSheet
import com.example.ui.signOutWithCleanup
import com.example.ui.theme.PrepBoardTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

enum class PrepTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
) {
    INTERVIEW(R.string.nav_interview, Icons.Filled.Forum, Icons.Outlined.Forum, "tab_interview"),
    BANK(R.string.nav_bank, Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks, "tab_bank"),
    HISTORY(R.string.nav_history, Icons.Filled.History, Icons.Outlined.History, "tab_history"),
}

private fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before UI or Firebase calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            PrepBoardTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    PrepBoardRoot()
                }
            }
        }
    }
}

@Composable
private fun PrepBoardRoot(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            PrepBoardApp(
                currentUserId = user.uid,
                displayName = user.displayName.orEmpty(),
                email = user.email.orEmpty(),
            )
        }
    }
}

@Composable
private fun PrepBoardApp(
    currentUserId: String,
    displayName: String,
    email: String,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val voiceAssistant = remember(context) { VoiceAssistant(context) }

    DisposableEffect(voiceAssistant) {
        onDispose { voiceAssistant.release() }
    }

    val viewModel: PrepBoardViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                PrepBoardViewModel(
                    repository = PrepBoardRepository(db),
                    aiService = InterviewAiService(),
                    currentUserId = currentUserId,
                )
            }
        }
    )

    val boardState by viewModel.boardState.collectAsStateWithLifecycle()
    val qaItemsState by viewModel.qaItemsState.collectAsStateWithLifecycle()
    val sessionsState by viewModel.sessionsState.collectAsStateWithLifecycle()
    val activeMessages by viewModel.activeMessagesState.collectAsStateWithLifecycle()
    val historyDetailMessages by viewModel.historyDetailMessagesState.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableStateOf(PrepTab.INTERVIEW) }
    var showProfileSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(boardState.snackbarMessage) {
        val msg = boardState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    val savedItems: List<QaItem> = (qaItemsState as? UiState.Success)?.data ?: emptyList()
    val sessionsList = (sessionsState as? UiState.Success)?.data ?: emptyList()
    val masteredCount = savedItems.count { it.parsedMastery == MasteryLevel.MASTERED }
    val totalMistakes = sessionsList.sumOf { it.mistakesCaught }

    var selectedHistorySessionId by remember { mutableStateOf<String?>(null) }
    var selectedHistorySessionTopic by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val useRail = maxWidth >= 700.dp

        val headerTitle = when (selectedTab) {
            PrepTab.INTERVIEW -> stringResource(R.string.app_name)
            PrepTab.BANK -> "Q&A Bank"
            PrepTab.HISTORY -> "History"
        }
        val headerSubtitle = when (selectedTab) {
            PrepTab.INTERVIEW -> "Teacher-led English interview practice"
            PrepTab.BANK -> "${savedItems.size} saved · $masteredCount mastered"
            PrepTab.HISTORY -> "${sessionsList.size} practice sessions"
        }

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = headerTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = headerSubtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    IconButton(
                        onClick = { showProfileSheet = true },
                        modifier = Modifier.testTag("profile_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AccountCircle,
                                contentDescription = "Open profile & stats",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                    ) {
                        PrepTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        PrepTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (selectedTab) {
                        PrepTab.INTERVIEW -> InterviewScreen(
                            boardState = boardState,
                            messages = activeMessages,
                            savedItems = savedItems,
                            voiceAssistant = voiceAssistant,
                            onSelectMode = viewModel::setMode,
                            onTopicChange = viewModel::setTopic,
                            onToggleDeepThinking = viewModel::toggleDeepThinking,
                            onDraftChange = viewModel::updateDraft,
                            onSend = { text, mode, topic, callback ->
                                viewModel.sendMessage(
                                    rawText = text,
                                    overrideMode = mode,
                                    overrideTopic = topic,
                                    onReplyReady = callback,
                                )
                            },
                            onSaveMessageToBank = { msg, draft ->
                                viewModel.saveCoachingMessageToBank(msg, draft)
                            },
                            onStartNewChat = { viewModel.startNewSession() },
                            onStartSavedQuiz = { viewModel.startSavedQuiz(savedItems) },
                            onTranscribeAudio = { bytes, autoSend ->
                                viewModel.transcribeAudio(
                                    audioBytes = bytes,
                                    autoSend = autoSend,
                                    onReplyReady = if (autoSend) {
                                        { spoken -> voiceAssistant.speak(spoken, "voice_sheet") }
                                    } else {
                                        null
                                    },
                                )
                            },
                            onRetry = viewModel::retryLastMessage,
                            onDismissError = viewModel::dismissError,
                            onShowMicMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                        )

                        PrepTab.BANK -> BankScreen(
                            qaItemsState = qaItemsState,
                            onQuizItems = { items ->
                                selectedTab = PrepTab.INTERVIEW
                                viewModel.startSavedQuiz(items)
                            },
                            onAskTeacherForBestAnswer = { item ->
                                selectedTab = PrepTab.INTERVIEW
                                viewModel.startNewSession(
                                    mode = BoardMode.COACH_ANSWER,
                                    topic = item.topic,
                                )
                                viewModel.sendMessage(
                                    rawText = "As my teacher, help me master this interview question: \"${item.question}\". Give me the best natural English answer and teach me key points to remember.",
                                    overrideMode = BoardMode.COACH_ANSWER,
                                    overrideTopic = item.topic,
                                )
                            },
                            onSaveQaItem = viewModel::saveManualQaItem,
                            onCycleMastery = viewModel::cycleMastery,
                            onDeleteItem = viewModel::deleteQaItem,
                        )

                        PrepTab.HISTORY -> HistoryScreen(
                            sessionsState = sessionsState,
                            detailMessages = historyDetailMessages,
                            voiceAssistant = voiceAssistant,
                            onSelectDetailSession = { sessionId ->
                                selectedHistorySessionId = sessionId
                                selectedHistorySessionTopic = sessionsList
                                    .firstOrNull { it.id == sessionId }
                                    ?.topic
                                viewModel.selectHistoryDetail(sessionId)
                            },
                            onResumeSession = { session ->
                                viewModel.resumeSession(session)
                                selectedTab = PrepTab.INTERVIEW
                            },
                            onSaveMessageFromHistory = { msg, draft ->
                                viewModel.saveCoachingMessageToBank(
                                    message = msg,
                                    fallbackUserDraft = draft,
                                    explicitSessionId = selectedHistorySessionId,
                                    explicitTopic = selectedHistorySessionTopic,
                                )
                            },
                            onDeleteSession = viewModel::deleteSession,
                        )
                    }
                }
            }
        }
    }

    if (showProfileSheet) {
        ProfileSheet(
            displayName = displayName,
            email = email,
            savedCount = savedItems.size,
            masteredCount = masteredCount,
            sessionsCount = sessionsList.size,
            totalMistakesCaught = totalMistakes,
            onSignOut = {
                voiceAssistant.stopSpeaking()
                signOutWithCleanup(credentialManager, scope)
            },
            onDismiss = { showProfileSheet = false },
        )
    }
}
