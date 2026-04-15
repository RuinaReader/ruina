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

package org.eu.nl.syu.yareader.ui.screens.audiobooks

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.audio.resumeChapterIndex
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.screens.library.LibraryUiDefaults
import org.eu.nl.syu.yareader.viewmodel.AudiobookDetailsViewModel

@Composable
fun AudiobookInfoScreen(
    bookId: Long,
    showIncognitoStrip: Boolean = false,
    isCurrentScreen: Boolean = true,
    onBack: () -> Unit,
    viewModel: AudiobookDetailsViewModel = viewModel()
) {
    val audiobook by viewModel.audiobook.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val savedMessage = stringResource(R.string.saved)

    var showUnsavedChangesDialog by remember { mutableStateOf(false) }
    var showCoverPreview by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var seriesDisplayName by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("") }
    var chapters by remember { mutableStateOf(emptyList<AudioChapter>()) }
    var loadedBookId by remember { mutableStateOf<Long?>(null) }
    var lastAppliedAudiobook by remember { mutableStateOf<AudiobookInfo?>(null) }

    fun loadAudiobookState(loaded: AudiobookInfo) {
        loadedBookId = loaded.id
        lastAppliedAudiobook = loaded
        title = loaded.title
        description = loaded.description.orEmpty()
        seriesDisplayName = loaded.series?.displayName.orEmpty()
        artist = loaded.artist.orEmpty()
        album = loaded.album.orEmpty()
        chapters = loaded.orderedChapters()
    }

    fun resetTitle() {
        val baseline = lastAppliedAudiobook ?: return
        title = baseline.scannerTitle?.takeIf { it.isNotBlank() } ?: baseline.title
    }

    fun resetDescription() {
        val baseline = lastAppliedAudiobook ?: return
        description = baseline.scannerDescription.orEmpty()
    }

    fun resetSeriesDisplayName() {
        val baseline = lastAppliedAudiobook ?: return
        seriesDisplayName = baseline.series?.scannerDisplayName?.takeIf { it.isNotBlank() }
            ?: baseline.series?.displayName.orEmpty()
    }

    fun resetArtist() {
        val baseline = lastAppliedAudiobook ?: return
        artist = baseline.scannerArtist.orEmpty()
    }

    fun resetAlbum() {
        val baseline = lastAppliedAudiobook ?: return
        album = baseline.scannerAlbum.orEmpty()
    }

    fun resetChapters() {
        val baseline = lastAppliedAudiobook ?: return
        chapters = baseline.orderedChapters()
    }

    fun moveChapter(chapters: List<AudioChapter>, draggedUri: String?, deltaY: Float): Triple<String?, Float, List<AudioChapter>> {
        val uri = draggedUri ?: return Triple(null, deltaY, chapters)
        var remaining = deltaY
        var currentUri = uri
        val thresholdPx = 72f
        var currentChapters = chapters.toMutableList()
        while (remaining > thresholdPx) {
            val currentIndex = currentChapters.indexOfFirst { it.uri == currentUri }
            if (currentIndex < 0 || currentIndex >= currentChapters.lastIndex) break
            currentChapters[currentIndex] = currentChapters[currentIndex + 1].also { currentChapters[currentIndex + 1] = currentChapters[currentIndex] }
            currentUri = currentChapters[currentIndex + 1].uri
            remaining -= thresholdPx
        }
        while (remaining < -thresholdPx) {
            val currentIndex = currentChapters.indexOfFirst { it.uri == currentUri }
            if (currentIndex <= 0) break
            currentChapters[currentIndex] = currentChapters[currentIndex - 1].also { currentChapters[currentIndex - 1] = currentChapters[currentIndex] }
            currentUri = currentChapters[currentIndex - 1].uri
            remaining += thresholdPx
        }
        return Triple(currentUri, remaining, currentChapters)
    }

    fun hasUnsavedChanges(): Boolean {
        val baseline = lastAppliedAudiobook ?: return false
        val baselineChapterUris = baseline.orderedChapters().map { it.uri }
        val currentChapterUris = chapters.map { it.uri }
        return title.trim() != baseline.title.trim() ||
            description.trim() != baseline.description.orEmpty().trim() ||
            (baseline.series != null && seriesDisplayName.trim() != baseline.series.displayName.orEmpty().trim()) ||
            artist.trim() != baseline.artist.orEmpty().trim() ||
            album.trim() != baseline.album.orEmpty().trim() ||
            currentChapterUris != baselineChapterUris
    }

    fun buildUpdatedAudiobook(): AudiobookInfo? {
        val baseline = lastAppliedAudiobook ?: return null
        val normalizedTitle = title.trim().ifEmpty { baseline.scannerTitle?.takeIf { it.isNotBlank() } ?: baseline.title }
        val normalizedDescription = description.trim().ifEmpty { null }
        val normalizedArtist = artist.trim().ifEmpty { null }
        val normalizedAlbum = album.trim().ifEmpty { null }
        val normalizedSeries = baseline.series?.copy(
            displayName = seriesDisplayName.trim().ifEmpty { null }
        )
        return baseline.copy(
            title = normalizedTitle,
            description = normalizedDescription,
            series = normalizedSeries,
            artist = normalizedArtist,
            album = normalizedAlbum,
            chapters = chapters.mapIndexed { index, chapter -> chapter.copy(sortOrder = index) }
        )
    }

    fun saveCurrentState(showFeedback: Boolean, onSaved: (() -> Unit)? = null) {
        val updated = buildUpdatedAudiobook() ?: return
        viewModel.saveAudiobook(updated) { saved ->
            if (saved) {
                loadAudiobookState(updated)
                if (showFeedback) {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(message = savedMessage)
                    }
                }
                onSaved?.invoke()
            }
        }
    }

    fun requestClose() {
        if (hasUnsavedChanges()) {
            showUnsavedChangesDialog = true
        } else {
            onBack()
        }
    }

    LaunchedEffect(bookId) {
        viewModel.loadAudiobook(bookId)
    }

    LaunchedEffect(audiobook?.id) {
        val loaded = audiobook ?: return@LaunchedEffect
        if (loadedBookId != loaded.id) {
            loadAudiobookState(loaded)
        }
    }

    PredictiveBackHandler(enabled = isCurrentScreen) { progress ->
        progress.collect { }
        requestClose()
    }

    BackHandler(enabled = showCoverPreview) {
        showCoverPreview = false
    }

    if (showUnsavedChangesDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedChangesDialog = false },
            title = { Text(stringResource(R.string.confirmation)) },
            text = { Text(stringResource(R.string.audiobooks_info_unsaved_changes_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showUnsavedChangesDialog = false
                    saveCurrentState(showFeedback = true) { onBack() }
                }) {
                    Text(stringResource(R.string.apply))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        showUnsavedChangesDialog = false
                        onBack()
                    }) {
                        Text(stringResource(R.string.discard_changes))
                    }
                    TextButton(onClick = { showUnsavedChangesDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            }
        )
    }

    if (showCoverPreview) {
        Dialog(
            onDismissRequest = { showCoverPreview = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.85f)) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val previewAudiobook = lastAppliedAudiobook ?: audiobook
                    if (previewAudiobook == null) {
                        CircularProgressIndicator()
                    } else {
                        AudiobookCover(
                            audiobook = previewAudiobook,
                            modifier = Modifier
                                .fillMaxSize(0.82f)
                                .clip(RoundedCornerShape(28.dp))
                        )
                    }
                }
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            if (hasUnsavedChanges()) {
                FloatingActionButton(onClick = { saveCurrentState(showFeedback = true) }) {
                    Icon(Icons.Filled.Save, contentDescription = stringResource(R.string.save))
                }
            }
        },
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarPaddingIfHidden(showIncognitoStrip)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconButton(onClick = { requestClose() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.audiobooks_info_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = lastAppliedAudiobook?.title ?: stringResource(R.string.loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    ) { paddingValues ->
        val baseline = lastAppliedAudiobook
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (baseline == null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator()
                            }
                        }
                    } else {
                        HeaderCard(
                            audiobook = baseline,
                            title = title,
                            chapterCount = chapters.size,
                            onCoverClick = { showCoverPreview = true }
                        )

                        EditableFieldSection(
                            label = stringResource(R.string.title),
                            value = title,
                            onValueChange = { title = it },
                            onReset = { resetTitle() }
                        )

                        EditableFieldSection(
                            label = stringResource(R.string.audiobooks_description),
                            value = description,
                            onValueChange = { description = it },
                            onReset = { resetDescription() },
                            singleLine = false,
                            minLines = 4,
                            maxLines = 8
                        )

                        if (baseline.series != null) {
                            EditableFieldSection(
                                label = stringResource(R.string.audiobooks_series_display_name),
                                value = seriesDisplayName,
                                onValueChange = { seriesDisplayName = it },
                                onReset = { resetSeriesDisplayName() }
                            )
                        }

                        EditableFieldSection(
                            label = stringResource(R.string.audiobooks_artist),
                            value = artist,
                            onValueChange = { artist = it },
                            onReset = { resetArtist() }
                        )

                        EditableFieldSection(
                            label = stringResource(R.string.audiobooks_album),
                            value = album,
                            onValueChange = { album = it },
                            onReset = { resetAlbum() }
                        )

                        ChapterOrderSection(
                            chapters = chapters,
                            onReset = { resetChapters() }
                        )

                        Spacer(modifier = Modifier.height(72.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderCard(
    audiobook: AudiobookInfo,
    title: String,
    chapterCount: Int,
    onCoverClick: () -> Unit
) {
    val effectiveSubtitle = audiobookSubtitle(audiobook)
    val totalDuration = audiobook.orderedChapters().sumOf { it.durationMs }
    val progress = if (chapterCount == 0) 0f else (audiobook.resumeChapterIndex() + 1).toFloat() / chapterCount.toFloat()

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(LibraryUiDefaults.BOOK_INFO_COVER_HEIGHT)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(onClick = onCoverClick),
                contentAlignment = Alignment.Center
            ) {
                AudiobookCover(
                    audiobook = audiobook,
                    modifier = Modifier.fillMaxSize(),
                    fallbackIconSize = 44.dp
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = title.ifBlank { audiobook.title },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = effectiveSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { }, label = { Text(stringResource(R.string.audiobooks_chapters_chip, chapterCount)) })
                    if (totalDuration > 0L) {
                        AssistChip(onClick = { }, label = { Text(audiobookFormatTime(totalDuration)) })
                    }
                }

                if (chapterCount > 0) {
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun EditableFieldSection(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onReset: () -> Unit,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = onReset) {
                Text(stringResource(R.string.reset))
            }
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines
        )
    }
}

@Composable
private fun ChapterOrderSection(
    chapters: List<AudioChapter>,
    onReset: () -> Unit
) {
    var draggedUri by remember { mutableStateOf<String?>(null) }
    var dragDistance by remember { mutableStateOf(0f) }
    var workingChapters by remember(chapters) { mutableStateOf(chapters) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = stringResource(R.string.audiobooks_chapter_order), style = MaterialTheme.typography.titleSmall)
                Text(
                    text = stringResource(R.string.audiobooks_chapter_order_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onReset) {
                Text(stringResource(R.string.reset_to_default))
            }
        }

        if (chapters.isEmpty()) {
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LibraryMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = stringResource(R.string.audiobooks_chapters_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.audiobooks_chapters_empty_message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                workingChapters.forEachIndexed { index, chapter ->
                    ChapterOrderRow(
                        chapter = chapter,
                        index = index,
                        isDragging = draggedUri == chapter.uri,
                        onDragStart = {
                            draggedUri = chapter.uri
                            dragDistance = 0f
                        },
                        onDragDelta = { delta ->
                            val result = moveChapter(workingChapters, draggedUri, dragDistance + delta)
                            draggedUri = result.first
                            dragDistance = result.second
                            workingChapters = result.third
                        },
                        onDragEnd = {
                            draggedUri = null
                            dragDistance = 0f
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ChapterOrderRow(
    chapter: AudioChapter,
    index: Int,
    isDragging: Boolean,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = String.format(java.util.Locale.getDefault(), "%02d", index + 1),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = audiobookChapterDisplayTitle(chapter),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = audiobookChapterDisplaySubtitle(chapter)
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (chapter.durationMs > 0L) {
                Text(
                    text = audiobookFormatTime(chapter.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                imageVector = Icons.Outlined.DragIndicator,
                contentDescription = null,
                tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(24.dp)
                    .pointerInput(chapter.uri) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { onDragStart() },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() },
                            onDrag = { _, dragAmount -> onDragDelta(dragAmount.y) }
                        )
                    }
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
    }
}

private fun moveChapter(
    chapters: List<AudioChapter>,
    draggedUri: String?,
    deltaY: Float
): Triple<String?, Float, List<AudioChapter>> {
    val uri = draggedUri ?: return Triple(null, deltaY, chapters)
    var remaining = deltaY
    var currentUri = uri
    var currentChapters = chapters.toMutableList()
    val thresholdPx = 72f
    while (remaining > thresholdPx) {
        val currentIndex = currentChapters.indexOfFirst { it.uri == currentUri }
        if (currentIndex < 0 || currentIndex >= currentChapters.lastIndex) break
        currentChapters[currentIndex] = currentChapters[currentIndex + 1].also { currentChapters[currentIndex + 1] = currentChapters[currentIndex] }
        currentUri = currentChapters[currentIndex + 1].uri
        remaining -= thresholdPx
    }
    while (remaining < -thresholdPx) {
        val currentIndex = currentChapters.indexOfFirst { it.uri == currentUri }
        if (currentIndex <= 0) break
        currentChapters[currentIndex] = currentChapters[currentIndex - 1].also { currentChapters[currentIndex - 1] = currentChapters[currentIndex] }
        currentUri = currentChapters[currentIndex - 1].uri
        remaining += thresholdPx
    }
    return Triple(currentUri, remaining, currentChapters)
}
