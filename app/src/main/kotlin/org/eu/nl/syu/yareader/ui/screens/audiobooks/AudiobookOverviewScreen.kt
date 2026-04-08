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

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Context
import android.net.Uri
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.effectiveDisplayName
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.audio.resumeChapterIndex
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.screens.library.LibraryUiDefaults
import org.eu.nl.syu.yareader.viewmodel.AudiobookDetailsViewModel

@Composable
fun AudiobookOverviewScreen(
    bookId: Long,
    showIncognitoStrip: Boolean = false,
    isCurrentScreen: Boolean = true,
    onBack: () -> Unit,
    onOpenChapter: (Int) -> Unit,
    onEditInfo: () -> Unit,
    viewModel: AudiobookDetailsViewModel = viewModel()
) {
    val audiobook by viewModel.audiobook.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val context = LocalContext.current
    val density = LocalDensity.current
    var coverBitmap by remember(audiobook?.coverUri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(bookId) {
        viewModel.loadAudiobook(bookId)
    }

    LaunchedEffect(audiobook?.coverUri) {
        coverBitmap = loadCoverBitmap(context, audiobook?.coverUri)
    }

    val loadedAudiobook = audiobook
    val chapters = loadedAudiobook?.orderedChapters().orEmpty()
    val resumeIndex = loadedAudiobook?.progress?.chapterIndex?.coerceIn(0, chapters.lastIndex.coerceAtLeast(0))
        ?: loadedAudiobook?.resumeChapterIndex()
    val totalDuration = chapters.sumOf { it.durationMs }
    val coverAspectRatio = coverBitmap?.let { bitmap ->
        val width = bitmap.width.coerceAtLeast(1)
        val height = bitmap.height.coerceAtLeast(1)
        width.toFloat() / height.toFloat()
    } ?: LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO
    val coverColor = coverBitmap?.let { bitmap -> Color(deriveAverageColor(bitmap)) }
        ?: MaterialTheme.colorScheme.surfaceVariant
    var descriptionExpanded by rememberSaveable(bookId) { mutableStateOf(false) }

    PredictiveBackHandler(enabled = isCurrentScreen) { progress ->
        progress.collect { }
        onBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(coverColor, MaterialTheme.colorScheme.surface),
                    startY = 0f,
                    endY = with(density) { 760.dp.toPx() }
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, top = 72.dp, end = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (loadedAudiobook == null) {
                item {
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
                item {
                    CoverBlock(
                        audiobook = loadedAudiobook,
                        coverBitmap = coverBitmap,
                        coverAspectRatio = coverAspectRatio,
                        coverColor = coverColor
                    )
                }
                item {
                    MetadataBlock(audiobook = loadedAudiobook)
                }
                item {
                    StatsBlock(
                        chapterCount = chapters.size,
                        totalDurationMs = totalDuration
                    )
                }
                item {
                    DescriptionBlock(
                        description = loadedAudiobook.description.orEmpty(),
                        expanded = descriptionExpanded,
                        onToggle = { descriptionExpanded = !descriptionExpanded }
                    )
                }
                item {
                    OverviewActionRow(
                        hasResumePosition = chapters.isNotEmpty(),
                        resumeIndex = resumeIndex,
                        onPlay = {
                            if (chapters.isNotEmpty()) {
                                onOpenChapter(resumeIndex ?: 0)
                            }
                        },
                        onEditInfo = onEditInfo
                    )
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.audiobooks_chapters_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.audiobooks_chapters_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (chapters.isEmpty() && !isLoading) {
                    item { EmptyChaptersState() }
                } else {
                    itemsIndexed(chapters, key = { _, chapter -> chapter.uri }) { index, chapter ->
                        ChapterRow(
                            chapter = chapter,
                            chapterIndex = index,
                            isCurrent = resumeIndex != null && index == resumeIndex,
                            onClick = { onOpenChapter(index) }
                        )
                    }
                }
            }
        }

        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarPaddingIfHidden(showIncognitoStrip)
                .padding(8.dp)
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
        }
    }
}

@Composable
private fun CoverBlock(
    audiobook: AudiobookInfo,
    coverBitmap: Bitmap?,
    coverAspectRatio: Float,
    coverColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .aspectRatio(coverAspectRatio)
            ) {
                if (coverBitmap != null) {
                    Image(
                        bitmap = coverBitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.book_cover),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(coverColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LibraryMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetadataBlock(audiobook: AudiobookInfo) {
    val seriesText = audiobook.series?.effectiveDisplayName().orEmpty().trim()
    val artistText = audiobook.artist.orEmpty().trim()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = audiobook.title.ifBlank { stringResource(R.string.untitled) },
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        if (seriesText.isNotBlank()) {
            Text(
                text = seriesText,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (artistText.isNotBlank()) {
            Text(
                text = artistText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        } else if (seriesText.isBlank()) {
            Text(
                text = audiobookSubtitle(audiobook),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StatsBlock(
    chapterCount: Int,
    totalDurationMs: Long
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(onClick = { }, label = { Text(stringResource(R.string.audiobooks_chapters_chip, chapterCount)) })
        if (totalDurationMs > 0L) {
            AssistChip(onClick = { }, label = { Text(audiobookFormatTime(totalDurationMs)) })
        }
    }
}

@Composable
private fun DescriptionBlock(
    description: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = stringResource(R.string.audiobooks_description), style = MaterialTheme.typography.titleMedium)
        OutlinedCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = description.ifBlank { stringResource(R.string.unknown) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (expanded) stringResource(R.string.less) else stringResource(R.string.more),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun OverviewActionRow(
    hasResumePosition: Boolean,
    resumeIndex: Int?,
    onPlay: () -> Unit,
    onEditInfo: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OverviewActionButton(
                label = if (hasResumePosition && resumeIndex != null) stringResource(R.string.audiobooks_resume_action) else stringResource(R.string.audiobooks_play_action),
                icon = Icons.Outlined.PlayArrow,
                onClick = onPlay,
                modifier = Modifier.weight(1f)
            )
            OverviewActionButton(
                label = stringResource(R.string.audiobooks_edit_info_action),
                icon = Icons.Filled.Edit,
                onClick = onEditInfo,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun OverviewActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TextButton(onClick = onClick, modifier = modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(imageVector = icon, contentDescription = null)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ChapterRow(
    chapter: org.eu.nl.syu.yareader.audio.AudioChapter,
    chapterIndex: Int,
    isCurrent: Boolean,
    onClick: () -> Unit
) {
    val title = audiobookChapterDisplayTitle(chapter)
    val subtitle = audiobookChapterDisplaySubtitle(chapter)

    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (isCurrent) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                } else {
                    Text(
                        text = String.format(java.util.Locale.getDefault(), "%02d", chapter.trackNumber ?: (chapterIndex + 1)),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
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
        }
    }
}

@Composable
private fun EmptyChaptersState() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

private suspend fun loadCoverBitmap(context: Context, coverUri: String?): Bitmap? = withContext(Dispatchers.IO) {
    val rawUri = coverUri?.trim().orEmpty()
    if (rawUri.isBlank()) {
        return@withContext null
    }

    try {
        val parsedUri = Uri.parse(rawUri)
        val bitmap = when {
            parsedUri.scheme.isNullOrBlank() -> BitmapFactory.decodeFile(rawUri)
            else -> context.contentResolver.openInputStream(parsedUri)?.use { inputStream ->
                BitmapFactory.decodeStream(inputStream)
            }
        }
        bitmap?.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
    } catch (_: Exception) {
        null
    }
}

private fun deriveAverageColor(bitmap: Bitmap): Int {
    val width = bitmap.width.coerceAtLeast(1)
    val height = bitmap.height.coerceAtLeast(1)
    val sampleWidth = minOf(width, 24)
    val sampleHeight = minOf(height, 24)
    var red = 0L
    var green = 0L
    var blue = 0L
    var count = 0L
    for (y in 0 until sampleHeight) {
        for (x in 0 until sampleWidth) {
            val pixel = bitmap.getPixel((x * width) / sampleWidth, (y * height) / sampleHeight)
            red += android.graphics.Color.red(pixel)
            green += android.graphics.Color.green(pixel)
            blue += android.graphics.Color.blue(pixel)
            count++
        }
    }
    if (count == 0L) return android.graphics.Color.rgb(0, 0, 0)
    return android.graphics.Color.rgb((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
}