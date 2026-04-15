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
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.viewmodel.AudiobookDetailsViewModel

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AudiobookChapterOrderScreen(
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
    var loadedBookId by remember { mutableStateOf<Long?>(null) }
    var workingChapters by remember { mutableStateOf(emptyList<AudioChapter>()) }
    var baselineChapterUris by remember { mutableStateOf(emptyList<String>()) }
    
    var draggedUri by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }

    fun loadWorkingState(loaded: AudiobookInfo) {
        val chapters = loaded.orderedChapters()
        loadedBookId = loaded.id
        workingChapters = chapters
        baselineChapterUris = chapters.map { it.uri }
    }

    fun hasUnsavedChanges(): Boolean {
        return workingChapters.map { it.uri } != baselineChapterUris
    }

    fun saveCurrentState(showFeedback: Boolean, onSaved: (() -> Unit)? = null) {
        val loaded = audiobook ?: return
        val orderedUris = workingChapters.map { it.uri }
        viewModel.updateChapterOrder(loaded, orderedUris) { saved ->
            if (saved) {
                baselineChapterUris = orderedUris
                loadWorkingState(loaded.copy(chapters = workingChapters.mapIndexed { index, chapter -> chapter.copy(sortOrder = index) }))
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
            loadWorkingState(loaded)
        }
    }

    PredictiveBackHandler(enabled = isCurrentScreen) { progress ->
        progress.collect { }
        requestClose()
    }

    BackHandler(enabled = draggedUri != null) {
        draggedUri = null
        dragOffset = 0f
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
                    val previewAudiobook = audiobook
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
                        text = stringResource(R.string.audiobooks_chapter_order),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = audiobook?.title ?: stringResource(R.string.loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    ) { paddingValues ->
        val loaded = audiobook
        val chapters = workingChapters
        val listState = rememberLazyListState()
        val density = LocalDensity.current

        // Approximate item height for swap logic (72.dp is closer to standard list item heights)
        val swapThresholdPx = with(density) { 72.dp.toPx() }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            userScrollEnabled = draggedUri == null
        ) {
            if (loaded == null) {
                item(key = "loading_state") {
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
                }
            } else {
                item(key = "header_card") {
                    AudiobookHeaderCard(
                        audiobook = loaded,
                        onCoverClick = { showCoverPreview = true }
                    )
                }

                if (chapters.isEmpty()) {
                    item(key = "empty_state") { EmptyChaptersState() }
                } else {
                    item(key = "hints_section") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.audiobooks_chapter_order_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(R.string.audiobooks_chapters_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    itemsIndexed(chapters, key = { _, chapter -> chapter.uri }) { index, chapter ->
                        val isDragging = draggedUri == chapter.uri
                        
                        // Apply beautiful animations to the list elements
                        val elevation by animateDpAsState(if (isDragging) 4.dp else 0.dp, label = "elevation")
                        val scale by animateFloatAsState(if (isDragging) 1.03f else 1f, label = "scale")
                        
                        val baseModifier = if (isDragging) Modifier else Modifier.animateItem()
                        
                        ChapterOrderRow(
                            chapter = chapter,
                            chapterIndex = index,
                            modifier = baseModifier
                                .zIndex(if (isDragging) 1f else 0f)
                                .graphicsLayer {
                                    if (isDragging) {
                                        translationY = dragOffset
                                        scaleX = scale
                                        scaleY = scale
                                        shadowElevation = elevation.toPx()
                                        clip = true
                                        shape = RoundedCornerShape(12.dp)
                                    }
                                },
                            isDragging = isDragging,
                            onDragStart = {
                                draggedUri = chapter.uri
                                dragOffset = 0f
                            },
                            onDragDelta = { delta ->
                                dragOffset += delta
                                val swapUp = dragOffset < -swapThresholdPx
                                val swapDown = dragOffset > swapThresholdPx
                                
                                if (swapUp || swapDown) {
                                    val currentIndex = workingChapters.indexOfFirst { it.uri == draggedUri }
                                    if (currentIndex >= 0) {
                                        val targetIndex = if (swapUp) currentIndex - 1 else currentIndex + 1
                                        if (targetIndex in workingChapters.indices) {
                                            val currentList = workingChapters.toMutableList()
                                            val temp = currentList[currentIndex]
                                            currentList[currentIndex] = currentList[targetIndex]
                                            currentList[targetIndex] = temp
                                            workingChapters = currentList
                                            
                                            // Provide feedback by resetting offset relative to the new slot
                                            dragOffset += if (swapUp) swapThresholdPx else -swapThresholdPx
                                        }
                                    }
                                }
                            },
                            onDragEnd = {
                                draggedUri = null
                                dragOffset = 0f
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudiobookHeaderCard(
    audiobook: AudiobookInfo,
    onCoverClick: () -> Unit
) {
    val orderedChapters = audiobook.orderedChapters()
    val chapterCount = orderedChapters.size
    val totalDuration = orderedChapters.sumOf { it.durationMs }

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
                    .size(88.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(onClick = onCoverClick),
                contentAlignment = Alignment.Center
            ) {
                AudiobookCover(audiobook = audiobook, modifier = Modifier.fillMaxSize())
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = audiobook.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = audiobook.artist ?: audiobook.series?.displayName ?: stringResource(R.string.audiobooks_standalone_label),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoPill(text = stringResource(R.string.audiobooks_chapters_chip, chapterCount))
                    if (totalDuration > 0L) {
                        InfoPill(text = formatTime(totalDuration))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterOrderRow(
    chapter: AudioChapter,
    chapterIndex: Int,
    modifier: Modifier = Modifier,
    isDragging: Boolean,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (isDragging) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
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
                    .background(if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = String.format(java.util.Locale.getDefault(), "%02d", chapterIndex + 1),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDragging) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = chapterDisplayTitle(chapter),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isDragging) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = chapterDisplaySubtitle(chapter)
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
                    text = formatTime(chapter.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Using DragHandle for a more intuitive UI element
            Icon(
                imageVector = Icons.Outlined.DragHandle,
                contentDescription = null,
                tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(32.dp)
                    .padding(4.dp)
                    .pointerInput(chapter.uri) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { onDragStart() },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() },
                            onDrag = { change, dragAmount -> 
                                change.consume()
                                onDragDelta(dragAmount.y) 
                            }
                        )
                    }
            )
            Spacer(modifier = Modifier.size(4.dp))
        }
    }
}

@Composable
private fun EmptyChaptersState() {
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
}

@Composable
private fun InfoPill(text: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AudiobookCover(audiobook: AudiobookInfo, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier,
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

private fun chapterDisplayTitle(chapter: AudioChapter): String {
    return firstNonBlank(chapter.title, chapter.fileName) ?: chapter.fileName
}

private fun chapterDisplaySubtitle(chapter: AudioChapter): String {
    return firstNonBlank(chapter.artist, chapter.album).orEmpty()
}

private fun firstNonBlank(vararg values: String?): String? {
    return values.firstOrNull { !it.isNullOrBlank() }?.trim()
}

private fun formatTime(ms: Long): String {
    return android.text.format.DateUtils.formatElapsedTime((ms / 1000).coerceAtLeast(0))
}
