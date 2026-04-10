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

import android.annotation.SuppressLint
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.FastRewind
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.audioBaseName
import org.eu.nl.syu.yareader.audio.parseAudioName
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.viewmodel.AudioPlayerViewModel
import java.util.Locale

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPlayerScreen(
    bookId: Long,
    chapterIndex: Int? = null,
    showIncognitoStrip: Boolean = false,
    onClose: () -> Unit,
    viewModel: AudioPlayerViewModel = viewModel()
) {
    val isPlaying by viewModel.isPlaying.collectAsState()
    val isBuffering by viewModel.isBuffering.collectAsState()
    val shuffleModeEnabled by viewModel.shuffleModeEnabled.collectAsState()
    val repeatMode by viewModel.repeatMode.collectAsState()
    val canSkipPrevious by viewModel.canSkipPrevious.collectAsState()
    val canSkipNext by viewModel.canSkipNext.collectAsState()
    val position by viewModel.positionMs.collectAsState()
    val duration by viewModel.durationMs.collectAsState()
    val audiobook by viewModel.currentAudiobook.collectAsState()
    val queue by viewModel.queue.collectAsState()
    val currentChapterIndex by viewModel.currentChapterIndex.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()

    val currentChapter = queue.getOrNull(currentChapterIndex)
    val effectiveDuration = duration
        .takeIf { it > 0L }
        ?: currentChapter?.durationMs
        ?: audiobook?.totalDurationMs
        ?: 0L

    LaunchedEffect(bookId, chapterIndex) {
        viewModel.connect()
        viewModel.loadAudiobook(bookId, chapterIndex = chapterIndex, playWhenReady = chapterIndex != null)
    }

    DisposableEffect(bookId) {
        onDispose { viewModel.saveProgress() }
    }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(position, effectiveDuration, isScrubbing) {
        if (!isScrubbing) {
            scrubPosition = position
                .coerceAtLeast(0L)
                .coerceAtMost(effectiveDuration.coerceAtLeast(1L))
                .toFloat()
        }
    }

    var showQueueSheet by remember { mutableStateOf(false) }
    val queueSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    Scaffold { _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarPaddingIfHidden(showIncognitoStrip)
                .navigationBarsPadding()
        ) {
            // ── Top bar ──────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(
                    onClick = {
                        scope.launch {
                            showQueueSheet = true
                            queueSheetState.show()
                        }
                    }
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.QueueMusic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.audiobooks_queue_title))
                }
            }

            // ── Artwork ───────────────────────────────────────────────────
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                val artSize = (maxWidth * 0.76f).coerceAtMost(320.dp).coerceAtLeast(180.dp)
                Box(
                    modifier = Modifier
                        .size(artSize)
                        .shadow(elevation = 24.dp, shape = RoundedCornerShape(24.dp))
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val cover = audiobook?.coverUri
                    if (cover.isNullOrBlank()) {
                        Icon(
                            Icons.Outlined.LibraryMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(72.dp)
                        )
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

            // ── Metadata ──────────────────────────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp)
                    .padding(top = 24.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val title = audiobook?.title ?: stringResource(R.string.untitled)
                val chapterTitle = currentChapter?.let { chapterDisplayTitle(it) }
                val chapterPos = stringResource(
                    R.string.audiobooks_chapter_position,
                    (currentChapterIndex + 1).coerceAtLeast(1),
                    queue.size.coerceAtLeast(1)
                )

                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )

                val subtitle = audiobook?.artist
                    ?: audiobook?.series?.displayName
                    ?: stringResource(R.string.audiobooks_standalone_label)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                if (chapterTitle != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = chapterTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = chapterPos,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = errorMessage.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // ── Seek slider ───────────────────────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Slider(
                    value = scrubPosition,
                    onValueChange = {
                        isScrubbing = true
                        scrubPosition = it.coerceIn(0f, effectiveDuration.coerceAtLeast(1L).toFloat())
                    },
                    onValueChangeFinished = {
                        isScrubbing = false
                        viewModel.seekTo(scrubPosition.toLong())
                    },
                    valueRange = 0f..effectiveDuration.coerceAtLeast(1L).toFloat(),
                    enabled = effectiveDuration > 0L && queue.isNotEmpty(),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val displayedPosition = if (isScrubbing) scrubPosition.toLong() else position
                    Text(
                        text = formatTime(displayedPosition),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatTime(effectiveDuration),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ── Transport controls ────────────────────────────────────────
            PlayerControls(
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                shuffleModeEnabled = shuffleModeEnabled,
                repeatMode = repeatMode,
                canSkipPrevious = canSkipPrevious,
                canSkipNext = canSkipNext,
                controlsEnabled = queue.isNotEmpty(),
                onTogglePlay = { if (isPlaying) viewModel.pause() else viewModel.play() },
                onPrevious = viewModel::previousChapter,
                onNext = viewModel::nextChapter,
                onSeekBackward = { viewModel.seekBy(-10_000L) },
                onSeekForward = { viewModel.seekBy(10_000L) },
                onToggleShuffle = viewModel::toggleShuffle,
                onToggleRepeat = viewModel::toggleRepeatMode,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
            )

            Spacer(Modifier.height(16.dp))
        }
    }

    // ── Queue bottom sheet ────────────────────────────────────────────────
    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            sheetState = queueSheetState
        ) {
            QueueSheetContent(
                queue = queue,
                currentChapterIndex = currentChapterIndex,
                isPlaying = isPlaying,
                onChapterClick = { index ->
                    viewModel.seekToChapter(index)
                    scope.launch { queueSheetState.hide() }
                    showQueueSheet = false
                }
            )
        }
    }
}

@Composable
private fun PlayerControls(
    isPlaying: Boolean,
    isBuffering: Boolean,
    shuffleModeEnabled: Boolean,
    repeatMode: Int,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    controlsEnabled: Boolean,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekBackward: () -> Unit,
    onSeekForward: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val repeatIcon = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat
    val repeatDescription = when (repeatMode) {
        Player.REPEAT_MODE_ONE -> stringResource(R.string.audiobooks_repeat_one)
        Player.REPEAT_MODE_ALL -> stringResource(R.string.audiobooks_repeat_all)
        else -> stringResource(R.string.audiobooks_repeat_off)
    }
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onToggleShuffle, enabled = controlsEnabled) {
            Icon(
                Icons.Outlined.Shuffle,
                contentDescription = stringResource(R.string.audiobooks_toggle_shuffle),
                tint = if (shuffleModeEnabled) activeColor else inactiveColor
            )
        }

        IconButton(onClick = onPrevious, enabled = controlsEnabled && canSkipPrevious) {
            Icon(Icons.Outlined.SkipPrevious, contentDescription = null, modifier = Modifier.size(28.dp))
        }

        IconButton(onClick = onSeekBackward, enabled = controlsEnabled) {
            Icon(
                Icons.Outlined.FastRewind,
                contentDescription = stringResource(R.string.audiobooks_seek_backward_10)
            )
        }

        // Play/pause button — primary circle
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(
                    color = if (controlsEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    shape = CircleShape
                )
                .clip(CircleShape)
                .clickable(enabled = controlsEnabled, onClick = onTogglePlay),
            contentAlignment = Alignment.Center
        ) {
            if (isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 3.dp
                )
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(38.dp)
                )
            }
        }

        IconButton(onClick = onSeekForward, enabled = controlsEnabled) {
            Icon(
                Icons.Outlined.FastForward,
                contentDescription = stringResource(R.string.audiobooks_seek_forward_10)
            )
        }

        IconButton(onClick = onNext, enabled = controlsEnabled && canSkipNext) {
            Icon(Icons.Outlined.SkipNext, contentDescription = null, modifier = Modifier.size(28.dp))
        }

        IconButton(onClick = onToggleRepeat, enabled = controlsEnabled) {
            Icon(
                repeatIcon,
                contentDescription = repeatDescription,
                tint = if (repeatMode == Player.REPEAT_MODE_OFF) inactiveColor else activeColor
            )
        }
    }
}

@Composable
private fun QueueSheetContent(
    queue: List<AudioChapter>,
    currentChapterIndex: Int,
    isPlaying: Boolean,
    onChapterClick: (Int) -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(currentChapterIndex) {
        if (currentChapterIndex >= 0 && currentChapterIndex < queue.size) {
            listState.animateScrollToItem(currentChapterIndex)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.audiobooks_queue_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
        )
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.navigationBarsPadding()
        ) {
            itemsIndexed(queue, key = { _, chapter -> chapter.uri }) { index, chapter ->
                QueueChapterRow(
                    chapter = chapter,
                    isCurrent = index == currentChapterIndex,
                    isPlaying = isPlaying,
                    fallbackTrackNumber = index + 1,
                    onClick = { onChapterClick(index) }
                )
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun QueueChapterRow(
    chapter: AudioChapter,
    isCurrent: Boolean,
    isPlaying: Boolean,
    fallbackTrackNumber: Int,
    onClick: () -> Unit
) {
    val displayTitle = chapterDisplayTitle(chapter)
    val displaySubtitle = chapterDisplaySubtitle(chapter)
    val trackNo = chapter.trackNumber ?: fallbackTrackNumber
    val backgroundColor = if (isCurrent) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Track number / playing indicator
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (isCurrent && isPlaying) {
                PlayingBarsIndicator()
            } else if (isCurrent) {
                Icon(
                    Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Text(
                    text = String.format(Locale.getDefault(), "%02d", trackNo),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else LocalContentColor.current
            )
            if (displaySubtitle.isNotBlank()) {
                Text(
                    text = displaySubtitle,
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
    }
}

@Composable
private fun PlayingBarsIndicator() {
    val infiniteTransition = rememberInfiniteTransition(label = "bars")
    val bar1 by infiniteTransition.animateFloat(
        initialValue = 0.3f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(400, easing = LinearEasing), RepeatMode.Reverse),
        label = "bar1"
    )
    val bar2 by infiniteTransition.animateFloat(
        initialValue = 0.7f, targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(500, easing = LinearEasing), RepeatMode.Reverse),
        label = "bar2"
    )
    val bar3 by infiniteTransition.animateFloat(
        initialValue = 0.5f, targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(350, easing = LinearEasing), RepeatMode.Reverse),
        label = "bar3"
    )
    val barColor = MaterialTheme.colorScheme.onPrimary
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(18.dp)
    ) {
        for (fraction in listOf(bar1, bar2, bar3)) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(fraction)
                    .background(barColor, RoundedCornerShape(2.dp))
            )
        }
    }
}

private fun chapterDisplayTitle(chapter: AudioChapter): String {
    val parsed = parseAudioName(chapter.fileName)
    return firstNonBlank(chapter.title, parsed.title, audioBaseName(chapter.fileName))
        ?: chapter.fileName
}

private fun chapterDisplaySubtitle(chapter: AudioChapter): String {
    val parsed = parseAudioName(chapter.fileName)
    val artist = firstNonBlank(chapter.artist, parsed.artist)
    val album = firstNonBlank(chapter.album, parsed.album)
    val metadataLine = listOfNotNull(artist, album)
        .distinctBy { it.lowercase(Locale.getDefault()) }
        .joinToString(" • ")

    if (metadataLine.isNotBlank()) {
        return metadataLine
    }
    val filename = audioBaseName(chapter.fileName)
    return if (filename.equals(chapterDisplayTitle(chapter), ignoreCase = true)) {
        ""
    } else {
        filename
    }
}

private fun firstNonBlank(vararg values: String?): String? {
    return values.firstOrNull { !it.isNullOrBlank() }?.trim()
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}
