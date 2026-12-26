package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.MasteryLevel
import com.example.data.QaItem
import com.example.data.SourceLanguage
import com.example.data.UiState

@Composable
fun BankScreen(
    qaItemsState: UiState<List<QaItem>>,
    onQuizItems: (List<QaItem>) -> Unit,
    onAskTeacherForBestAnswer: (QaItem) -> Unit,
    onSaveQaItem: (
        existingId: String?,
        question: String,
        answer: String,
        topic: String,
        sourceLanguage: SourceLanguage,
        mastery: MasteryLevel,
        notes: String,
        onDone: () -> Unit,
    ) -> Unit,
    onCycleMastery: (QaItem) -> Unit,
    onDeleteItem: (QaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedTopic by remember { mutableStateOf("All") }
    var editingItem by remember { mutableStateOf<QaItem?>(null) }
    var showEditorSheet by remember { mutableStateOf(false) }
    var itemToDelete by remember { mutableStateOf<QaItem?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        when (qaItemsState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            is UiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        Text(
                            text = qaItemsState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(18.dp),
                        )
                    }
                }
            }
            is UiState.Success -> {
                val allItems = qaItemsState.data
                val topics = remember(allItems) {
                    listOf("All") + allItems.map { it.topic }.filter { it.isNotBlank() }.distinct().sorted()
                }
                val filteredItems = remember(allItems, searchQuery, selectedTopic) {
                    allItems.filter { item ->
                        val matchesTopic = selectedTopic == "All" ||
                            item.topic.equals(selectedTopic, ignoreCase = true)
                        val q = searchQuery.trim()
                        val matchesQuery = q.isEmpty() ||
                            item.question.contains(q, ignoreCase = true) ||
                            item.answer.contains(q, ignoreCase = true) ||
                            item.topic.contains(q, ignoreCase = true)
                        matchesTopic && matchesQuery
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 820.dp),
                ) {
                    // Search bar
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search saved questions or answers…") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = "Search",
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("bank_search_input"),
                    )

                    if (allItems.isNotEmpty()) {
                        // Quiz CTA Banner
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .clickable { onQuizItems(filteredItems.ifEmpty { allItems }) }
                                .testTag("bank_quiz_all_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Quiz,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(26.dp),
                                    )
                                    Column {
                                        Text(
                                            text = if (selectedTopic == "All") {
                                                "Quiz me on all ${allItems.size} saved Q&As"
                                            } else {
                                                "Quiz me on $selectedTopic (${filteredItems.size})"
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                        Text(
                                            text = "Practice like a real teacher-led interview",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Outlined.PlayArrow,
                                    contentDescription = "Start quiz",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }

                        Spacer(Modifier.height(6.dp))

                        // Dynamic Topic chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            topics.forEach { topic ->
                                val selected = topic == selectedTopic
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedTopic = topic },
                                    label = { Text(topic) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                    shape = RoundedCornerShape(100.dp),
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                )
                            }
                        }
                    }

                    if (allItems.isEmpty()) {
                        EmptyBankView(
                            onAddClick = {
                                editingItem = null
                                showEditorSheet = true
                            },
                            modifier = Modifier.weight(1f),
                        )
                    } else if (filteredItems.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "No saved questions match \"$searchQuery\".",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 96.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(filteredItems, key = { it.id }) { item ->
                                QaBankCard(
                                    item = item,
                                    onPracticeSingle = { onQuizItems(listOf(item)) },
                                    onPolishWithTeacher = { onAskTeacherForBestAnswer(item) },
                                    onCycleMastery = { onCycleMastery(item) },
                                    onEdit = {
                                        editingItem = item
                                        showEditorSheet = true
                                    },
                                    onDelete = { itemToDelete = item },
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                editingItem = null
                showEditorSheet = true
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .testTag("add_qa_fab"),
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = stringResource(R.string.add_question),
            )
        }
    }

    if (showEditorSheet) {
        QaEditorSheet(
            existing = editingItem,
            onDismiss = { showEditorSheet = false },
            onSave = { q, a, topic, lang, mastery, notes ->
                onSaveQaItem(editingItem?.id, q, a, topic, lang, mastery, notes) {
                    showEditorSheet = false
                }
            },
        )
    }

    itemToDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Delete saved Q&A?") },
            text = {
                Text(
                    "\"${item.question.take(80)}\" will be removed from your saved question bank.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteItem(item)
                        itemToDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_qa_button"),
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun EmptyBankView(
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_bank)
    } else {
        null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 260.dp)
                .clip(RoundedCornerShape(22.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp)),
        ) {
            AsyncImage(
                model = R.drawable.img_empty_bank,
                contentDescription = "Stacked study cards illustration",
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f),
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.empty_bank_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.empty_bank_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onAddClick,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.testTag("empty_bank_add_button"),
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Add Your First Q&A")
        }
    }
}

@Composable
private fun QaBankCard(
    item: QaItem,
    onPracticeSingle: () -> Unit,
    onPolishWithTeacher: () -> Unit,
    onCycleMastery: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val masteryColor = when (item.parsedMastery) {
        MasteryLevel.MASTERED -> MaterialTheme.colorScheme.primaryContainer
        MasteryLevel.PRACTICING -> MaterialTheme.colorScheme.tertiaryContainer
        MasteryLevel.NEW -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val masteryTextColor = when (item.parsedMastery) {
        MasteryLevel.MASTERED -> MaterialTheme.colorScheme.onPrimaryContainer
        MasteryLevel.PRACTICING -> MaterialTheme.colorScheme.onTertiaryContainer
        MasteryLevel.NEW -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(100.dp),
                    ) {
                        Text(
                            text = item.topic,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Surface(
                        color = masteryColor,
                        shape = RoundedCornerShape(100.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable(onClick = onCycleMastery),
                    ) {
                        Text(
                            text = item.parsedMastery.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = masteryTextColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                if (item.practiceCount > 0L) {
                    Text(
                        text = buildString {
                            append("${item.practiceCount}×")
                            if (item.lastScore != null) append(" · ${item.lastScore}/10")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = item.question,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (item.answer.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = item.answer,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (item.keyPoints.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Key points: ${item.keyPoints.take(2).joinToString(" • ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = onPracticeSingle,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Practice", style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(
                        onClick = onPolishWithTeacher,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Coach", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Edit Q&A",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete Q&A",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QaEditorSheet(
    existing: QaItem?,
    onDismiss: () -> Unit,
    onSave: (
        question: String,
        answer: String,
        topic: String,
        sourceLanguage: SourceLanguage,
        mastery: MasteryLevel,
        notes: String,
    ) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var question by remember(existing) { mutableStateOf(existing?.question.orEmpty()) }
    var answer by remember(existing) { mutableStateOf(existing?.answer.orEmpty()) }
    var topic by remember(existing) { mutableStateOf(existing?.topic ?: "Pakistan") }
    var notes by remember(existing) { mutableStateOf(existing?.notes.orEmpty()) }
    var sourceLanguage by remember(existing) {
        mutableStateOf(existing?.parsedLanguage ?: SourceLanguage.EN)
    }
    var mastery by remember(existing) {
        mutableStateOf(existing?.parsedMastery ?: MasteryLevel.NEW)
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (existing == null) "Add Interview Q&A" else "Edit Saved Q&A",
                style = MaterialTheme.typography.headlineSmall,
            )

            OutlinedTextField(
                value = question,
                onValueChange = {
                    question = it.take(1500)
                    validationError = null
                },
                label = { Text("Interview Question") },
                placeholder = { Text("e.g., Why is Pakistan important strategically?") },
                minLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qa_editor_question_input"),
            )

            OutlinedTextField(
                value = answer,
                onValueChange = { answer = it.take(6000) },
                label = { Text("Best / My Answer (optional)") },
                placeholder = { Text("Leave blank and tap Coach later to generate the best answer.") },
                minLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qa_editor_answer_input"),
            )

            OutlinedTextField(
                value = topic,
                onValueChange = { topic = it.take(80) },
                label = { Text("Topic / Interest") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qa_editor_topic_input"),
            )

            Text(
                text = "Original Language",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SourceLanguage.entries.forEach { lang ->
                    FilterChip(
                        selected = sourceLanguage == lang,
                        onClick = { sourceLanguage = lang },
                        label = { Text(lang.label) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it.take(1000) },
                label = { Text("Personal Notes (optional)") },
                placeholder = { Text("Points to remember or common mistake to avoid") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            if (validationError != null) {
                Text(
                    text = validationError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Button(
                onClick = {
                    if (question.trim().length < 2) {
                        validationError = "Please enter an interview question."
                    } else {
                        onSave(question, answer, topic, sourceLanguage, mastery, notes)
                    }
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("qa_editor_save_button"),
            ) {
                Text(if (existing == null) "Save to Q&A Bank" else "Update Q&A")
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}
