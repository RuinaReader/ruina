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

import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.audioBaseName
import org.eu.nl.syu.yareader.audio.effectiveDisplayName
import org.eu.nl.syu.yareader.audio.parseAudioName

@Composable
internal fun AudiobookCover(
    audiobook: AudiobookInfo,
    modifier: Modifier = Modifier,
    fallbackIconSize: Dp = 36.dp
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 1.dp
    ) {
        if (audiobook.coverUri.isNullOrBlank()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.LibraryMusic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(fallbackIconSize)
                )
            }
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

internal fun audiobookSubtitle(audiobook: AudiobookInfo): String {
    return audiobook.artist?.takeIf { it.isNotBlank() }
        ?: audiobook.series?.effectiveDisplayName()?.takeIf { it.isNotBlank() }
        ?: audiobook.folderName.takeIf { it.isNotBlank() }
        ?: "Standalone"
}

internal fun audiobookChapterDisplayTitle(chapter: AudioChapter): String {
    val parsed = parseAudioName(chapter.fileName)
    return audiobookFirstNonBlank(chapter.title, parsed.title, audioBaseName(chapter.fileName))
        ?: chapter.fileName
}

internal fun audiobookChapterDisplaySubtitle(chapter: AudioChapter): String {
    val parsed = parseAudioName(chapter.fileName)
    val artist = audiobookFirstNonBlank(chapter.artist, parsed.artist)
    val album = audiobookFirstNonBlank(chapter.album, parsed.album)
    val metadataLine = listOfNotNull(artist, album)
        .distinctBy { it.lowercase() }
        .joinToString(" • ")

    if (metadataLine.isNotBlank()) {
        return metadataLine
    }
    val filename = audioBaseName(chapter.fileName)
    return if (filename.equals(audiobookChapterDisplayTitle(chapter), ignoreCase = true)) {
        ""
    } else {
        filename
    }
}

internal fun audiobookFormatTime(ms: Long): String {
    return DateUtils.formatElapsedTime((ms / 1000).coerceAtLeast(0))
}

internal fun audiobookFirstNonBlank(vararg values: String?): String? {
    return values.firstOrNull { !it.isNullOrBlank() }?.trim()
}