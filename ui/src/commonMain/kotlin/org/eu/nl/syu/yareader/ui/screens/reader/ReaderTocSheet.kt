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

package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.ui.platform.PageScrollbar
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.stringResource
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The table of contents. It opens at the chapter that is being read. A ribbon lies across that line,
 * and reaches as far as the chapter has been read.
 */
@Composable
fun ReaderTocSheet(
    entries: List<ReaderTocItemUi>,
    currentPage: Int,
    pageCount: Int,
    onSelectPage: (Int) -> Unit
) {
    // The page is rarely the first one of a chapter: it belongs to the last one that has begun
    val current = remember(entries, currentPage) { entries.indexOfLast { it.page <= currentPage } }
    val progress = remember(entries, current, currentPage, pageCount) { chapterProgress(entries, current, currentPage, pageCount) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (current - 3).coerceAtLeast(0))
    // Laid into the book when the page opens. Kept here: the line may be scrolled away and come back
    val reach = remember { Animatable(0f) }
    LaunchedEffect(progress) { reach.animateTo(progress ?: 0f, spring(dampingRatio = .8f, stiffness = Spring.StiffnessLow)) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(Res.string.action_toc),
            modifier = Modifier.padding(start = 28.dp, end = 28.dp, bottom = 10.dp),
            style = MaterialTheme.typography.headlineSmall,
            fontFamily = Literata,
            fontWeight = FontWeight.SemiBold
        )
        Box {
            LazyColumn(state = list, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
                itemsIndexed(entries, contentType = { index, _ -> if (index == current) "current" else "chapter" }) { index, entry ->
                    val isCurrent = index == current
                    val progressText = progress?.let { stringResource(Res.string.toc_chapter_progress, (it * 100).roundToInt()) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectPage(entry.page) }
                            .semantics {
                                selected = isCurrent
                                if (isCurrent && progressText != null) stateDescription = progressText
                            }
                    ) {
                        TocLine(entry, isCurrent, LocalContentColor.current, MaterialTheme.colorScheme.onSurfaceVariant)
                        if (isCurrent) {
                            // The same line once more in the colours for the ribbon, and only as far as the ribbon goes
                            val ink = MaterialTheme.colorScheme.onPrimary
                            TocLine(
                                entry, isCurrent = true, titleColor = ink, pageColor = ink,
                                modifier = Modifier
                                    .matchParentSize()
                                    .clearAndSetSemantics {}
                                    .underRibbon(MaterialTheme.colorScheme.primary) { reach.value }
                            )
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 28.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            PageScrollbar(list)
        }
    }
}

@Composable
private fun TocLine(
    entry: ReaderTocItemUi,
    isCurrent: Boolean,
    titleColor: Color,
    pageColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 28.dp + ((entry.level - 1).coerceIn(0, 4) * 18).dp, end = 28.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = entry.title.ifBlank { "–" },
            modifier = Modifier.weight(1f).padding(end = 16.dp),
            color = titleColor,
            style = TextStyle(
                fontFamily = Literata,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 17.sp,
                lineHeight = 23.sp
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = entry.page.toString(),
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            color = pageColor
        )
    }
}

/** Draws a ribbon as high as the content, and of the content only what lies on it. */
private fun Modifier.underRibbon(color: Color, reach: () -> Float): Modifier = drawWithCache {
    val shape = Path()
    val notch = min(size.height * .3f, 14.dp.toPx())
    val shortest = notch + 10.dp.toPx()
    val isRtl = layoutDirection == LayoutDirection.Rtl
    onDrawWithContent {
        // At the very beginning it still looks out from the edge
        val tip = shortest + (size.width - shortest) * reach().coerceIn(0f, 1f)
        // The end of the chapter is the end of the line, without a notch
        val cut = min(notch, size.width - tip)
        fun x(value: Float) = if (isRtl) size.width - value else value
        shape.rewind()
        shape.moveTo(x(0f), 0f)
        shape.lineTo(x(tip), 0f)
        shape.lineTo(x(tip - cut), size.height / 2)
        shape.lineTo(x(tip), size.height)
        shape.lineTo(x(0f), size.height)
        shape.close()
        drawPath(shape, color)
        clipPath(shape) { this@onDrawWithContent.drawContent() }
    }
}

/**
 * How much of the chapter [current] has been read when [page] is open: its last page counts as all of it.
 *
 * @return null if there is no chapter, or if nobody knows yet where it ends.
 */
internal fun chapterProgress(entries: List<ReaderTocItemUi>, current: Int, page: Int, pageCount: Int): Float? {
    val first = entries.getOrNull(current)?.page ?: return null
    val next = entries.drop(current + 1).firstOrNull { it.page > first }?.page ?: (pageCount + 1)
    if (next <= first) return null
    return ((page - first + 1f) / (next - first)).coerceIn(0f, 1f)
}

data class ReaderTocItemUi(
    val page: Int,
    val title: String,
    val level: Int
)
