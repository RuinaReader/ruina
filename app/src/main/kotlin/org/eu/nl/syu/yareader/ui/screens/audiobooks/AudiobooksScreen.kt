@file:OptIn(androidx.compose.material.ExperimentalMaterialApi::class)

package org.eu.nl.syu.yareader.ui.screens.audiobooks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Reorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import coil.compose.AsyncImage
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.viewmodel.AudiobooksViewModel

@Composable
fun AudiobooksScreen(
    onOpenPlayer: (Long) -> Unit,
    viewModel: AudiobooksViewModel = viewModel()
) {
    val items by viewModel.audiobooks.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val refreshState = rememberPullRefreshState(isLoading, onRefresh = { viewModel.refresh() })
    val listState = rememberLazyListState()

    Box(modifier = Modifier.fillMaxSize().pullRefresh(refreshState)) {
        LazyColumn(state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.id ?: it.folderPath }) { audiobook ->
                AudiobookRow(
                    audiobook = audiobook,
                    onOpenPlayer = onOpenPlayer,
                    onRenameSeries = { displayName -> viewModel.renameSeries(audiobook, displayName) },
                    onReorderChapters = { orderedUris -> viewModel.updateChapterOrder(audiobook, orderedUris) }
                )
            }
        }
        PullRefreshIndicator(refreshing = isLoading, state = refreshState, modifier = Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun AudiobookRow(
    audiobook: AudiobookInfo,
    onOpenPlayer: (Long) -> Unit,
    onRenameSeries: (String) -> Unit,
    onReorderChapters: (List<String>) -> Unit
) {
    var showEdit by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth().clickable { audiobook.id?.let(onOpenPlayer) },
        colors = CardDefaults.cardColors(containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer)
    ) {
        androidx.compose.material3.ListItem(
            headlineContent = { Text(audiobook.title) },
            supportingContent = {
                val subtitle = buildString {
                    append(audiobook.chapters.size)
                    append(" chapters")
                    audiobook.series?.displayName?.let {
                        append(" • ")
                        append(it)
                    }
                }
                Text(subtitle)
            },
            leadingContent = { AudiobookCover(audiobook = audiobook) },
            trailingContent = {
                IconButton(onClick = { showEdit = true }) {
                    Icon(Icons.Outlined.Edit, contentDescription = null)
                }
            }
        )
    }

    if (showEdit) {
        AudiobookEditDialog(
            audiobook = audiobook,
            onDismiss = { showEdit = false },
            onRenameSeries = {
                onRenameSeries(it)
                showEdit = false
            },
            onReorderChapters = {
                onReorderChapters(it)
                showEdit = false
            }
        )
    }
}

@Composable
private fun AudiobookEditDialog(
    audiobook: AudiobookInfo,
    onDismiss: () -> Unit,
    onRenameSeries: (String) -> Unit,
    onReorderChapters: (List<String>) -> Unit
) {
    var seriesName by remember { mutableStateOf(audiobook.series?.displayName.orEmpty()) }
    var chapters by remember { mutableStateOf(audiobook.chapters.sortedBy { it.sortOrder }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(audiobook.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (audiobook.series != null) {
                    OutlinedTextField(
                        value = seriesName,
                        onValueChange = { seriesName = it },
                        label = { Text("Series name") },
                        singleLine = true
                    )
                }
                Text("Chapter order")
                chapters.forEachIndexed { index, chapter ->
                    ChapterOrderRow(
                        chapter = chapter,
                        canMoveUp = index > 0,
                        canMoveDown = index < chapters.lastIndex,
                        onMoveUp = {
                            val newList = chapters.toMutableList()
                            newList[index] = newList[index - 1].also { newList[index - 1] = newList[index] }
                            chapters = newList
                        },
                        onMoveDown = {
                            val newList = chapters.toMutableList()
                            newList[index] = newList[index + 1].also { newList[index + 1] = newList[index] }
                            chapters = newList
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (audiobook.series != null && seriesName.isNotBlank()) onRenameSeries(seriesName.trim())
                onReorderChapters(chapters.map { it.uri })
            }) { Text(stringResource(R.string.show)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.back)) } }
    )
}

@Composable
private fun ChapterOrderRow(
    chapter: AudioChapter,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = chapter.title, modifier = Modifier.weight(1f))
        IconButton(onClick = onMoveUp, enabled = canMoveUp) { Icon(Icons.Outlined.Reorder, contentDescription = "Move up") }
        IconButton(onClick = onMoveDown, enabled = canMoveDown) { Icon(Icons.Outlined.Reorder, contentDescription = "Move down") }
    }
}

@Composable
private fun AudiobookCover(audiobook: AudiobookInfo) {
    val cover = audiobook.coverUri
    Box(
        modifier = Modifier
            .height(56.dp)
            .width(56.dp)
            .clip(androidx.compose.material3.MaterialTheme.shapes.medium)
            .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (cover.isNullOrBlank()) {
            Icon(Icons.Outlined.LibraryMusic, contentDescription = null)
        } else {
            AsyncImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
