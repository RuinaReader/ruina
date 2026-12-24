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

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Reorder
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.ui.theme.LocalIsDarkTheme
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.effectiveDisplayName
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.audio.resumeChapterIndex
import org.eu.nl.syu.yareader.ui.components.overview.OverviewActionSpec
import org.eu.nl.syu.yareader.ui.components.overview.CoverPreviewDialog
import org.eu.nl.syu.yareader.ui.components.overview.OverviewCoverFrame
import org.eu.nl.syu.yareader.ui.components.overview.OverviewDescriptionCard
import org.eu.nl.syu.yareader.ui.components.overview.OverviewEmptyState
import org.eu.nl.syu.yareader.ui.components.overview.OverviewScreen
import org.eu.nl.syu.yareader.ui.components.overview.OverviewSectionTitle
import org.eu.nl.syu.yareader.ui.components.overview.deriveThemeColors
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.settings.SettingsPrefs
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
    onReorderChapters: () -> Unit,
    viewModel: AudiobookDetailsViewModel = viewModel()
) {
    val audiobook by viewModel.audiobook.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val context = LocalContext.current
    val isDarkTheme = LocalIsDarkTheme.current
    val appPrefs = context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
    val swatchCode = appPrefs.getString(SettingsPrefs.PREF_KEY_OVERVIEW_PALETTE_SWATCH, SettingsManager.OverviewPaletteSwatch.MUTED.code)
    val brightnessCode = appPrefs.getString(SettingsPrefs.PREF_KEY_OVERVIEW_PALETTE_BRIGHTNESS, SettingsManager.OverviewPaletteBrightness.AUTO.code)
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
    val themeColors = coverBitmap?.let { deriveThemeColors(bitmap = it, swatchCode = swatchCode, brightnessCode = brightnessCode, isDarkTheme = isDarkTheme) }
    val coverColor = themeColors?.backgroundColor?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceVariant
    val contentColor = themeColors?.textColor?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurface
    var descriptionExpanded by rememberSaveable(bookId) { mutableStateOf(false) }
    var showCoverPreview by rememberSaveable(bookId) { mutableStateOf(false) }
    val isLoadingContent = loadedAudiobook == null

    if (showCoverPreview && loadedAudiobook != null) {
        CoverPreviewDialog(
            bitmap = coverBitmap,
            contentDescription = stringResource(R.string.book_cover),
            onDismiss = { showCoverPreview = false },
            showIncognitoStrip = showIncognitoStrip,
            aspectRatio = coverAspectRatio
        ) {
            Icon(
                imageVector = Icons.Outlined.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp)
            )
        }
    }

    OverviewScreen(
        coverColor = coverColor,
        contentColor = contentColor,
        showIncognitoStrip = showIncognitoStrip,
        isCurrentScreen = isCurrentScreen,
        onBack = onBack,
        loading = isLoadingContent,
        topContent = {
            if (loadedAudiobook == null) {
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
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OverviewCoverFrame(
                        bitmap = coverBitmap,
                        coverColor = coverColor,
                        aspectRatio = coverAspectRatio,
                        contentDescription = stringResource(R.string.book_cover),
                        onClick = { showCoverPreview = true },
                        onClickLabel = stringResource(R.string.expand_book_cover)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LibraryMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                    MetadataBlock(audiobook = loadedAudiobook)
                }
            }
        },
        actionRows = if (loadedAudiobook == null) emptyList() else listOf(
            listOf(
                OverviewActionSpec(
                    label = if (chapters.isNotEmpty() && resumeIndex != null) stringResource(R.string.audiobooks_resume_action) else stringResource(R.string.audiobooks_play_action),
                    icon = Icons.Outlined.PlayArrow,
                    onClick = { if (chapters.isNotEmpty()) onOpenChapter(resumeIndex ?: 0) }
                ),
                OverviewActionSpec(
                    label = stringResource(R.string.audiobooks_edit_info_action),
                    icon = Icons.Filled.Edit,
                    onClick = onEditInfo
                ),
                OverviewActionSpec(
                    label = stringResource(R.string.audiobooks_reorder_chapters_action),
                    icon = Icons.Outlined.Reorder,
                    onClick = onReorderChapters
                )
            )
        ),
        body = {
            if (loadedAudiobook != null) {
                item { StatsBlock(chapterCount = chapters.size, totalDurationMs = totalDuration) }
                item {
                    OverviewDescriptionCard(
                        title = stringResource(R.string.audiobooks_description),
                        description = loadedAudiobook.description.orEmpty(),
                        expanded = descriptionExpanded,
                        emptyText = stringResource(R.string.unknown),
                        onToggle = { descriptionExpanded = !descriptionExpanded },
                        contentColor = contentColor,
                        coverColor = coverColor
                    )
                }
                item {
                    OverviewSectionTitle(
                        title = stringResource(R.string.audiobooks_chapters_title),
                        subtitle = stringResource(R.string.audiobooks_chapters_hint),
                        contentColor = contentColor
                    )
                }
                if (chapters.isEmpty() && !isLoading) {
                    item {
                        OverviewEmptyState(
                            icon = Icons.Outlined.LibraryMusic,
                            title = stringResource(R.string.audiobooks_chapters_empty_title),
                            message = stringResource(R.string.audiobooks_chapters_empty_message),
                            contentColor = contentColor
                        )
                    }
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
    )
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
