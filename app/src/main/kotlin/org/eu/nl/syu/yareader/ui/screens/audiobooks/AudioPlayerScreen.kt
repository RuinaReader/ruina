/*
 * book reader based on crengine-ng
 * Copyright (C) 2026 by LXReader contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package org.eu.nl.syu.yareader.ui.screens.audiobooks

import android.annotation.SuppressLint
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import coil.compose.AsyncImage
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.audioBaseName
import org.eu.nl.syu.yareader.audio.parseAudioName
import org.eu.nl.syu.yareader.viewmodel.AudioPlayerViewModel
import java.util.Locale

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun AudioPlayerScreen(
    bookId: Long,
    chapterIndex: Int? = null,
    onClose: () -> Unit,
    viewModel: AudioPlayerViewModel = viewModel()
) {
    val connected by viewModel.connected.collectAsState()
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

    val cover = audiobook?.coverUri
    var isScrubbing by remember { androidx.compose.runtime.mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(position, effectiveDuration, isScrubbing) {
        if (!isScrubbing) {
            scrubPosition = position
                .coerceAtLeast(0L)
                .coerceAtMost(effectiveDuration.coerceAtLeast(1L))
                .toFloat()
        }
    }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                }
                Text(
                    text = stringResource(R.string.audiobooks_player_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.close))
                }
            }
        }
    ) { padding->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(8.dp, 0.dp),
                //contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    PlayerHeroCard(
                        coverUri = cover,
                        title = audiobook?.title ?: stringResource(R.string.untitled),
                        subtitle = audiobook?.artist
                            ?: audiobook?.series?.displayName
                            ?: stringResource(R.string.audiobooks_standalone_label),
                        album = audiobook?.album,
                        chapterCount = queue.size,
                        totalDurationMs = audiobook?.totalDurationMs ?: effectiveDuration
                    )
                }

                item {
                    PlaybackSummaryCard(
                        audiobook = audiobook,
                        queueSize = queue.size,
                        currentChapterIndex = currentChapterIndex,
                        currentChapter = currentChapter,
                        isPlaying = isPlaying,
                        position = position,
                        duration = effectiveDuration
                    )
                }

                item {
                    NowPlayingCard(
                        chapter = currentChapter,
                        chapterIndex = currentChapterIndex,
                        totalChapters = queue.size
                    )
                }

                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Slider(
                                value = scrubPosition,
                                onValueChange = {
                                    isScrubbing = true
                                    scrubPosition =
                                        it.coerceIn(0f, effectiveDuration.coerceAtLeast(1L).toFloat())
                                },
                                onValueChangeFinished = {
                                    isScrubbing = false
                                    viewModel.seekTo(scrubPosition.toLong())
                                },
                                valueRange = 0f..effectiveDuration.coerceAtLeast(1L).toFloat(),
                                enabled = effectiveDuration > 0L && queue.isNotEmpty()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                val displayedPosition =
                                    if (isScrubbing) scrubPosition.toLong() else position
                                Text(formatTime(displayedPosition))
                                Text(formatTime(effectiveDuration))
                            }
                        }
                    }
                }

                item {
                    PlaybackControlsCard(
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
                        onToggleRepeat = viewModel::toggleRepeatMode
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    item {
                        Text(
                            text = errorMessage.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.audiobooks_queue_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (connected) {
                                stringResource(R.string.audiobooks_connected)
                            } else {
                                stringResource(R.string.audiobooks_connecting)
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                itemsIndexed(queue, key = { _, chapter -> chapter.uri }) { index, chapter ->
                    ChapterQueueRow(
                        chapter = chapter,
                        isCurrent = index == currentChapterIndex,
                        isPlaying = isPlaying,
                        fallbackTrackNumber = index + 1,
                        onClick = {
                            val chapterIndex = queue.indexOfFirst { it.uri == chapter.uri }
                            if (chapterIndex >= 0) viewModel.seekToChapter(chapterIndex)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaybackSummaryCard(
    audiobook: org.eu.nl.syu.yareader.audio.AudiobookInfo?,
    queueSize: Int,
    currentChapterIndex: Int,
    currentChapter: AudioChapter?,
    isPlaying: Boolean,
    position: Long,
    duration: Long
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.audiobooks_now_playing),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = audiobook?.title ?: stringResource(R.string.untitled),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = currentChapter?.let { chapterDisplayTitle(it) } ?: stringResource(R.string.loading),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = {}, label = { Text(stringResource(R.string.audiobooks_chapters_chip, queueSize)) })
                AssistChip(onClick = {}, label = { Text(formatTime(duration)) })
                AssistChip(onClick = {}, label = { Text(if (isPlaying) "Playing" else "Paused") })
            }
            if (duration > 0L) {
                LinearProgressIndicator(
                    progress = { position.coerceAtLeast(0L).toFloat() / duration.toFloat() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                text = stringResource(
                    R.string.audiobooks_chapter_position,
                    (currentChapterIndex + 1).coerceAtLeast(1),
                    queueSize.coerceAtLeast(1)
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PlayerHeroCard(
    coverUri: String?,
    title: String,
    subtitle: String,
    album: String?,
    chapterCount: Int,
    totalDurationMs: Long
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BoxWithConstraints(contentAlignment = Alignment.Center) {
                val artworkSize = (maxWidth * 0.72f)
                    .coerceAtMost(280.dp)
                    .coerceAtLeast(176.dp)
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    if (coverUri.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .size(artworkSize)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.LibraryMusic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(68.dp)
                            )
                        }
                    } else {
                        AsyncImage(
                            model = coverUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(artworkSize)
                        )
                    }
                }
            }

            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            if (!album.isNullOrBlank() && !album.equals(title, ignoreCase = true)) {
                Text(
                    text = album,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = {},
                    label = { Text(stringResource(R.string.audiobooks_chapters_chip, chapterCount)) }
                )
                AssistChip(
                    onClick = {},
                    label = { Text(formatTime(totalDurationMs)) }
                )
            }
        }
    }
}

@Composable
private fun NowPlayingCard(
    chapter: AudioChapter?,
    chapterIndex: Int,
    totalChapters: Int
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.audiobooks_now_playing),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (chapter == null) {
                Text(
                    text = stringResource(R.string.loading),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                val title = chapterDisplayTitle(chapter)
                val subtitle = chapterDisplaySubtitle(chapter)
                val trackNo = chapter.trackNumber ?: (chapterIndex + 1).coerceAtLeast(1)
                Text(
                    text = String.format(Locale.getDefault(), "%02d. %s", trackNo, title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = stringResource(
                        R.string.audiobooks_chapter_position,
                        (chapterIndex + 1).coerceAtLeast(1),
                        totalChapters.coerceAtLeast(1)
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.paddingFromBaseline(top = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun PlaybackControlsCard(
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
    onToggleRepeat: () -> Unit
) {
    val repeatIcon = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat
    val repeatDescription = when (repeatMode) {
        Player.REPEAT_MODE_ONE -> stringResource(R.string.audiobooks_repeat_one)
        Player.REPEAT_MODE_ALL -> stringResource(R.string.audiobooks_repeat_all)
        else -> stringResource(R.string.audiobooks_repeat_off)
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleShuffle, enabled = controlsEnabled) {
                    Icon(
                        imageVector = Icons.Outlined.Shuffle,
                        contentDescription = stringResource(R.string.audiobooks_toggle_shuffle),
                        tint = if (shuffleModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onPrevious, enabled = controlsEnabled && canSkipPrevious) {
                    Icon(Icons.Outlined.SkipPrevious, contentDescription = null)
                }
                IconButton(onClick = onSeekBackward, enabled = controlsEnabled) {
                    Icon(
                        imageVector = Icons.Outlined.FastRewind,
                        contentDescription = stringResource(R.string.audiobooks_seek_backward_10)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .alpha(if (controlsEnabled) 1f else 0.45f)
                        .background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape)
                        .clickable(enabled = controlsEnabled, onClick = onTogglePlay),
                    contentAlignment = Alignment.Center
                ) {
                    if (isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(30.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 3.dp
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                IconButton(onClick = onSeekForward, enabled = controlsEnabled) {
                    Icon(
                        imageVector = Icons.Outlined.FastForward,
                        contentDescription = stringResource(R.string.audiobooks_seek_forward_10)
                    )
                }
                IconButton(onClick = onNext, enabled = controlsEnabled && canSkipNext) {
                    Icon(Icons.Outlined.SkipNext, contentDescription = null)
                }
                IconButton(onClick = onToggleRepeat, enabled = controlsEnabled) {
                    Icon(
                        imageVector = repeatIcon,
                        contentDescription = repeatDescription,
                        tint = if (repeatMode == Player.REPEAT_MODE_OFF) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ChapterQueueRow(
    chapter: AudioChapter,
    isCurrent: Boolean,
    isPlaying: Boolean,
    fallbackTrackNumber: Int,
    onClick: () -> Unit
) {
    val displayTitle = chapterDisplayTitle(chapter)
    val displaySubtitle = chapterDisplaySubtitle(chapter)
    val trackNo = chapter.trackNumber ?: fallbackTrackNumber

    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = String.format(Locale.getDefault(), "%02d. %s", trackNo, displayTitle),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (displaySubtitle.isNotBlank()) {
                    Text(
                        text = displaySubtitle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (chapter.durationMs > 0L) {
                    Text(
                        text = formatTime(chapter.durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isCurrent && isPlaying) {
                    LinearProgressIndicator(modifier = Modifier.size(width = 56.dp, height = 4.dp))
                }
            }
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
