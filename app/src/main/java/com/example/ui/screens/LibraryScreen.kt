package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.VocabCard
import com.example.domain.MasteryLevel
import com.example.ui.viewmodel.LibraryFilter
import com.example.ui.viewmodel.VocabListUiState
import kotlin.math.ceil

@Composable
fun LibraryScreen(
    vocabState: VocabListUiState,
    searchQuery: String,
    activeFilter: LibraryFilter,
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (LibraryFilter) -> Unit,
    onPronounce: (String) -> Unit,
    onUpdateWord: (cardId: String, meaningZh: String, note: String?, sentence: String?) -> Unit,
    onDeleteWord: (VocabCard) -> Unit,
    onGoToScan: () -> Unit
) {
    var editingCard by remember { mutableStateOf<VocabCard?>(null) }
    var deletingCard by remember { mutableStateOf<VocabCard?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.library_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (vocabState is VocabListUiState.Success) {
                    Text(
                        text = "${vocabState.cards.size} 個單字",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Search Input
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.library_search_hint)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = stringResource(R.string.scan_clear)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_search_input")
            )

            // Filter Chips
            val allCards = (vocabState as? VocabListUiState.Success)?.cards.orEmpty()
            val now = System.currentTimeMillis()
            val dueCount = remember(allCards) { allCards.count { it.isDue(now) } }
            val learningCount = remember(allCards) {
                allCards.count { it.masteryEnum() == MasteryLevel.LEARNING || it.masteryEnum() == MasteryLevel.NEW }
            }
            val masteredCount = remember(allCards) {
                allCards.count { it.masteryEnum() == MasteryLevel.MASTERED }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LibraryFilterChip(
                    label = "${stringResource(R.string.library_filter_all)} (${allCards.size})",
                    selected = activeFilter == LibraryFilter.ALL,
                    onClick = { onFilterChange(LibraryFilter.ALL) },
                    testTag = "filter_all"
                )
                LibraryFilterChip(
                    label = "${stringResource(R.string.library_filter_due)} ($dueCount)",
                    selected = activeFilter == LibraryFilter.DUE,
                    onClick = { onFilterChange(LibraryFilter.DUE) },
                    testTag = "filter_due"
                )
                LibraryFilterChip(
                    label = "${stringResource(R.string.library_filter_learning)} ($learningCount)",
                    selected = activeFilter == LibraryFilter.LEARNING,
                    onClick = { onFilterChange(LibraryFilter.LEARNING) },
                    testTag = "filter_learning"
                )
                LibraryFilterChip(
                    label = "${stringResource(R.string.library_filter_mastered)} ($masteredCount)",
                    selected = activeFilter == LibraryFilter.MASTERED,
                    onClick = { onFilterChange(LibraryFilter.MASTERED) },
                    testTag = "filter_mastered"
                )
            }

            // List Content
            when (vocabState) {
                is VocabListUiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }

                is VocabListUiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = vocabState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }

                is VocabListUiState.Success -> {
                    val filtered = remember(allCards, searchQuery, activeFilter) {
                        val q = searchQuery.trim().lowercase()
                        allCards.filter { card ->
                            val matchesFilter = when (activeFilter) {
                                LibraryFilter.ALL -> true
                                LibraryFilter.DUE -> card.isDue(now)
                                LibraryFilter.LEARNING -> card.masteryEnum() != MasteryLevel.MASTERED
                                LibraryFilter.MASTERED -> card.masteryEnum() == MasteryLevel.MASTERED
                            }
                            val matchesQuery = q.isEmpty() ||
                                card.word.lowercase().contains(q) ||
                                card.meaningZh.lowercase().contains(q) ||
                                (card.sourceSentence?.lowercase()?.contains(q) == true)
                            matchesFilter && matchesQuery
                        }
                    }

                    if (allCards.isEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_empty_vocab_1796728258733),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(160.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                )
                                Text(
                                    text = stringResource(R.string.library_empty_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.library_empty_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = onGoToScan,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DocumentScanner,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("開始拍照收藏單字")
                                }
                            }
                        }
                    } else if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "找不到符合條件的單字",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(filtered, key = { it.id }) { card ->
                                VocabListItemCard(
                                    card = card,
                                    nowMillis = now,
                                    onPronounce = { onPronounce(card.word) },
                                    onClick = { editingCard = card },
                                    onDeleteClick = { deletingCard = card }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    editingCard?.let { card ->
        EditVocabDialog(
            card = card,
            onDismiss = { editingCard = null },
            onSave = { meaning, note, sentence ->
                onUpdateWord(card.id, meaning, note, sentence)
                editingCard = null
            }
        )
    }

    deletingCard?.let { card ->
        AlertDialog(
            onDismissRequest = { deletingCard = null },
            containerColor = MaterialTheme.colorScheme.background,
            title = { Text(stringResource(R.string.library_delete_confirm_title)) },
            text = { Text(stringResource(R.string.library_delete_confirm_body, card.word)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteWord(card)
                        deletingCard = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("刪除")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingCard = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun LibraryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label, style = MaterialTheme.typography.labelLarge) },
        shape = RoundedCornerShape(999.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.primary
        ),
        modifier = Modifier.testTag(testTag)
    )
}

@Composable
private fun VocabListItemCard(
    card: VocabCard,
    nowMillis: Long,
    onPronounce: () -> Unit,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val dueLabel = remember(card.nextReviewAtMillis, nowMillis) {
        val diff = card.nextReviewAtMillis - nowMillis
        if (diff <= 0L) {
            "現在可複習"
        } else {
            val hours = ceil(diff / 3_600_000.0).toInt()
            if (hours < 24) "${hours} 小時後複習" else "${ceil(hours / 24.0).toInt()} 天後複習"
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .testTag("vocab_item_${card.normalizedWord}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = card.word,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!card.phonetic.isNullOrBlank()) {
                        Text(
                            text = card.phonetic,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onPronounce,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = stringResource(R.string.word_sheet_pronounce),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "刪除 ${card.word}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Text(
                text = card.meaningZh,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (!card.sourceSentence.isNullOrBlank()) {
                Text(
                    text = card.sourceSentence,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MasteryPill(card.masteryEnum())
                Text(
                    text = dueLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (card.isDue(nowMillis)) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EditVocabDialog(
    card: VocabCard,
    onDismiss: () -> Unit,
    onSave: (meaningZh: String, note: String?, sentence: String?) -> Unit
) {
    var meaning by remember(card.id) { mutableStateOf(card.meaningZh) }
    var note by remember(card.id) { mutableStateOf(card.contextNote.orEmpty()) }
    var sentence by remember(card.id) { mutableStateOf(card.sourceSentence.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = {
            Text(
                text = "${card.word} · ${stringResource(R.string.library_edit_note)}",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = meaning,
                    onValueChange = { meaning = it },
                    label = { Text("中文釋義") },
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sentence,
                    onValueChange = { sentence = it },
                    label = { Text("原句例句") },
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("個人筆記 / AI 提示") },
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        meaning.trim(),
                        note.trim().takeIf { it.isNotEmpty() },
                        sentence.trim().takeIf { it.isNotEmpty() }
                    )
                },
                enabled = meaning.isNotBlank()
            ) {
                Text("儲存同步")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
