/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.effectiveDisplayName
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.stringResource
import java.util.Locale

internal val library get() = AppServices.current.audioLibrary

internal val player get() = AppServices.current.audioPlayer

/** How much of the book has been heard at this place, from 0 to 1. */
internal fun heardShare(chapters: List<AudioChapter>, index: Int, positionMs: Long): Float {
    val total = chapters.sumOf { it.durationMs }
    if (total <= 0L) return if (chapters.isEmpty()) 0f else index.toFloat() / chapters.size
    return ((chapters.take(index).sumOf { it.durationMs } + positionMs).toFloat() / total).coerceIn(0f, 1f)
}

internal fun AudiobookInfo.heardShare(): Float =
    progress?.let { heardShare(orderedChapters(), it.chapterIndex, it.positionMs) } ?: 0f

internal fun isHeard(share: Float) = share >= .995f

/** Who wrote it, and the series it belongs to. */
internal fun AudiobookInfo.byline(): String =
    listOfNotNull(artist?.trim()?.ifEmpty { null }, series?.effectiveDisplayName()?.trim()?.ifEmpty { null }).joinToString(" · ")

/** 1:02:07 */
internal fun clock(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return if (seconds >= 3600) String.format(Locale.US, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    else String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
}

/** 1 h 2 min */
@Composable
internal fun spokenTime(ms: Long): String {
    val minutes = ((ms + 30_000) / 60_000).coerceAtLeast(1)
    return when {
        minutes < 60 -> stringResource(Res.string.audio_minutes, minutes.toInt())
        minutes % 60 == 0L -> stringResource(Res.string.audio_hours, (minutes / 60).toInt())
        else -> stringResource(Res.string.audio_hours_minutes, (minutes / 60).toInt(), (minutes % 60).toInt())
    }
}

/** A chapter in the table of contents. */
@Composable
internal fun AudioChapterRow(chapter: AudioChapter, isCurrent: Boolean, isPlaying: Boolean, side: Dp, onClick: () -> Unit) {
    Column(modifier = Modifier.clickable(onClick = onClick).semantics { selected = isCurrent }) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = side, vertical = 15.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isCurrent) SoundBars(isPlaying)
            Text(
                text = chapter.title,
                modifier = Modifier.weight(1f),
                style = TextStyle(
                    fontFamily = Literata, fontSize = 17.sp, lineHeight = 23.sp,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (chapter.durationMs > 0) {
                Text(clock(chapter.durationMs), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider(modifier = Modifier.padding(horizontal = side), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Three bars that dance while something is heard. */
@Composable
internal fun SoundBars(isPlaying: Boolean, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    if (!isPlaying || !AppServices.current.areAnimationsOn) {
        Spacer(modifier.size(18.dp).drawBehind { for (i in 0..2) bar(i, .35f, color) })
        return
    }
    val dance = rememberInfiniteTransition(label = "bars")
    val heights = listOf(430 to .3f, 560 to .5f, 380 to .2f).map { (time, low) ->
        dance.animateFloat(low, 1f, infiniteRepeatable(tween(time), RepeatMode.Reverse), label = "bar")
    }
    Spacer(modifier.size(18.dp).drawBehind { heights.forEachIndexed { i, height -> bar(i, height.value, color) } })
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.bar(index: Int, height: Float, color: androidx.compose.ui.graphics.Color) {
    val width = size.width * .2f
    drawRect(color, Offset(size.width * .1f + index * size.width * .3f, size.height * (1 - height)), Size(width, size.height * height))
}
