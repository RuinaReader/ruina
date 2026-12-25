/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

@file:OptIn(androidx.compose.material.ExperimentalMaterialApi::class)

package org.eu.nl.syu.yareader.ui.screens.audiobooks

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Reorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import org.eu.nl.syu.yareader.ui.theme.Literata
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import coil.compose.AsyncImage
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.effectiveDisplayName
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.audio.resumeChapterIndex
import org.eu.nl.syu.yareader.ui.screens.library.LibraryUiDefaults
import org.eu.nl.syu.yareader.viewmodel.AudiobooksViewModel

@Composable
fun AudiobooksScreen(
    onOpenAudiobook: (Long) -> Unit,
    viewModel: AudiobooksViewModel = viewModel()
) {
    val items by viewModel.audiobooks.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val refreshState = rememberPullRefreshState(isLoading, onRefresh = { viewModel.refresh() })

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pullRefresh(refreshState)
    ) {
        if (items.isEmpty() && !isLoading) {
            EmptyAudiobooksState()
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val seriesItems = items.filter { it.series != null }
                val standaloneItems = items.filter { it.series == null }

                if (seriesItems.isNotEmpty()) {
                    item {
                        SectionHeader(title = stringResource(R.string.audiobooks_series_header))
                    }
                    items(seriesItems, key = { it.id ?: it.folderPath }) { audiobook ->
                        AudiobookCard(
                            audiobook = audiobook,
                            onOpenAudiobook = onOpenAudiobook
                        )
                    }
                }

                if (standaloneItems.isNotEmpty()) {
                    item {
                        SectionHeader(title = stringResource(R.string.audiobooks_standalone_header))
                    }
                    items(standaloneItems, key = { it.id ?: it.folderPath }) { audiobook ->
                        AudiobookCard(
                            audiobook = audiobook,
                            onOpenAudiobook = onOpenAudiobook
                        )
                    }
                }
            }
        }

        PullRefreshIndicator(
            refreshing = isLoading,
            state = refreshState,
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun EmptyAudiobooksState() {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Outlined.LibraryMusic, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.audiobooks_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            fontFamily = Literata,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.audiobooks_empty_message),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun AudiobookCard(
    audiobook: AudiobookInfo,
    onOpenAudiobook: (Long) -> Unit
) {
    val orderedChapters = audiobook.orderedChapters()
    val progressIndex = audiobook.progress?.chapterIndex?.coerceIn(0, orderedChapters.lastIndex.coerceAtLeast(0)) ?: audiobook.resumeChapterIndex()
    val progressFraction = if (orderedChapters.isEmpty()) 0f else (progressIndex + 1).toFloat() / orderedChapters.size.toFloat()

    Card(
        modifier = Modifier.fillMaxWidth().clickable(enabled = audiobook.id != null) { audiobook.id?.let(onOpenAudiobook) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            AudiobookCover(
                audiobook = audiobook,
                modifier = Modifier
                    .height(LibraryUiDefaults.AUDIOBOOK_COVER_HEIGHT)
                    .aspectRatio(LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(audiobook.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    text = audiobook.artist ?: audiobook.series?.effectiveDisplayName() ?: stringResource(R.string.audiobooks_standalone_label),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LinearProgressIndicator(progress = { progressFraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.audiobooks_chapters_chip, orderedChapters.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (audiobook.totalDurationMs > 0L) {
                        Text(
                            text = audiobookFormatTime(audiobook.totalDurationMs),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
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
    var chapters by remember { mutableStateOf(audiobook.orderedChapters()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(audiobook.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (audiobook.series != null) {
                    OutlinedTextField(
                        value = seriesName,
                        onValueChange = { seriesName = it },
                        label = { Text(stringResource(R.string.audiobooks_series_name)) },
                        singleLine = true
                    )
                }
                Text(stringResource(R.string.audiobooks_chapter_order))
                chapters.forEachIndexed { index, chapter ->
                    ChapterOrderRow(
                        chapter = chapter,
                        canMoveUp = index > 0,
                        canMoveDown = index < chapters.lastIndex,
                        onMoveUp = {
                            val reordered = chapters.toMutableList()
                            reordered[index] = reordered[index - 1].also { reordered[index - 1] = reordered[index] }
                            chapters = reordered
                        },
                        onMoveDown = {
                            val reordered = chapters.toMutableList()
                            reordered[index] = reordered[index + 1].also { reordered[index + 1] = reordered[index] }
                            chapters = reordered
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (audiobook.series != null && seriesName.isNotBlank()) onRenameSeries(seriesName.trim())
                onReorderChapters(chapters.map { it.uri })
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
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
        Text(text = chapter.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = onMoveUp, enabled = canMoveUp) { Icon(Icons.Outlined.Reorder, contentDescription = null) }
        IconButton(onClick = onMoveDown, enabled = canMoveDown) { Icon(Icons.Outlined.Reorder, contentDescription = null) }
    }
}

@Composable
private fun AudiobookCover(audiobook: AudiobookInfo) {
    Box(
        modifier = Modifier
            .size(84.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (audiobook.coverUri.isNullOrBlank()) {
            Icon(Icons.Outlined.LibraryMusic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        } else {
            AsyncImage(
                model = audiobook.coverUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
