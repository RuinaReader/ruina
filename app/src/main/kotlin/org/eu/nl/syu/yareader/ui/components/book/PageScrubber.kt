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

package org.eu.nl.syu.yareader.ui.components.book

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** A chapter and the page it begins on. */
internal data class ChapterMark(val page: Int, val title: String)

/**
 * The pages of the book seen from the side, with a ribbon at the open one. Longer edges are where
 * chapters begin. The book only turns to the page when the finger is lifted.
 */
@Composable
internal fun PageScrubber(
    page: Int,
    pageCount: Int,
    chapters: List<ChapterMark>,
    onGoToPage: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val pages = pageCount.coerceAtLeast(1)
    var open by remember(page) { mutableIntStateOf(page.coerceIn(1, pages)) }
    var dragged by remember { mutableStateOf<Int?>(null) }
    val shown = dragged ?: open
    val chapter = remember(chapters, shown) { chapters.lastOrNull { it.page <= shown } }
    val goTo by rememberUpdatedState(onGoToPage)
    val haptics = LocalHapticFeedback.current
    val position = stringResource(Res.string.home_page_of, shown, pages)
    val label = stringResource(Res.string.action_goto)

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = chapter?.title.orEmpty(),
                modifier = Modifier.weight(1f),
                style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(text = position, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val ink = MaterialTheme.colorScheme.onSurface
        val ribbonColor = MaterialTheme.colorScheme.primary
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height(64.dp)
                .semantics {
                    contentDescription = label
                    stateDescription = position
                    progressBarRangeInfo = ProgressBarRangeInfo(shown.toFloat(), 1f..pages.toFloat())
                    setProgress { target ->
                        open = target.roundToInt().coerceIn(1, pages)
                        goTo(open)
                        true
                    }
                }
                .pointerInput(pages, chapters) {
                    val starts = chapters.mapTo(HashSet()) { it.page }
                    fun pageAt(x: Float) = (x / size.width * (pages - 1)).roundToInt().coerceIn(0, pages - 1) + 1
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        dragged = pageAt(down.position.x)
                        val finished = horizontalDrag(down.id) { change ->
                            change.consume()
                            val next = pageAt(change.position.x)
                            if (next != dragged && next in starts) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            dragged = next
                        }
                        val target = dragged
                        if (finished && target != null && target != open) {
                            open = target
                            goTo(target)
                        }
                        dragged = null
                    }
                }
                .drawWithCache {
                    val step = 4.dp.toPx()
                    val count = (size.width / step).toInt().coerceIn(1, maxOf(pages, 2) * 4)
                    val gap = size.width / count
                    val thickness = 1.5f.dp.toPx()
                    val low = 26.dp.toPx()
                    val high = 40.dp.toPx()
                    val bottom = size.height - 4.dp.toPx()
                    val beginnings = BooleanArray(count + 1)
                    for (mark in chapters) beginnings[((mark.page - 1f) / maxOf(pages - 1, 1) * count).roundToInt().coerceIn(0, count)] = true
                    val ribbon = Path()
                    onDrawBehind {
                        val at = (shown - 1f) / maxOf(pages - 1, 1) * size.width
                        for (i in 0..count) {
                            val x = i * gap
                            // Not cut quite evenly
                            val height = if (beginnings[i]) high else low - (i * 37 % 5) * .7f.dp.toPx()
                            drawRect(ink, Offset(x - thickness / 2, bottom - height), Size(thickness, height), alpha = if (x <= at) .7f else .24f)
                        }
                        val width = 14.dp.toPx()
                        val left = (at - width / 2).coerceIn(0f, size.width - width)
                        val length = if (dragged != null) size.height else size.height * .84f
                        ribbon.rewind()
                        ribbon.moveTo(left, 0f)
                        ribbon.lineTo(left + width, 0f)
                        ribbon.lineTo(left + width, length)
                        ribbon.lineTo(left + width / 2, length - width * .45f)
                        ribbon.lineTo(left, length)
                        ribbon.close()
                        drawPath(ribbon, ribbonColor)
                    }
                }
        ) {}
    }
}
