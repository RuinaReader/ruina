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

package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.theme.Literata

/** The table of contents. It opens at the chapter that is being read, which has the ribbon. */
@Composable
fun ReaderTocSheet(
    entries: List<ReaderTocItemUi>,
    currentPage: Int,
    onSelectPage: (Int) -> Unit
) {
    // The page is rarely the first one of a chapter: it belongs to the last one that has begun
    val current = remember(entries, currentPage) { entries.indexOfLast { it.page <= currentPage } }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (current - 3).coerceAtLeast(0))
    val ribbon = MaterialTheme.colorScheme.primary
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.action_toc),
            modifier = Modifier.padding(start = 28.dp, end = 28.dp, bottom = 10.dp),
            style = MaterialTheme.typography.headlineSmall,
            fontFamily = Literata,
            fontWeight = FontWeight.SemiBold
        )
        LazyColumn(state = list, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(entries, contentType = { _, _ -> "chapter" }) { index, entry ->
                val isCurrent = index == current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectPage(entry.page) }
                        .semantics { selected = isCurrent }
                        .drawBehind {
                            if (!isCurrent) return@drawBehind
                            val height = 18.dp.toPx()
                            val length = 18.dp.toPx()
                            val top = (size.height - height) / 2
                            drawPath(
                                Path().apply {
                                    moveTo(0f, top)
                                    lineTo(length, top)
                                    lineTo(length - height * .35f, top + height / 2)
                                    lineTo(length, top + height)
                                    lineTo(0f, top + height)
                                    close()
                                },
                                ribbon
                            )
                        }
                        .padding(start = 28.dp + ((entry.level - 1).coerceIn(0, 4) * 18).dp, end = 28.dp, top = 14.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = entry.title.ifBlank { "–" },
                        modifier = Modifier.weight(1f).padding(end = 16.dp),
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(Modifier.padding(horizontal = 28.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

data class ReaderTocItemUi(
    val page: Int,
    val title: String,
    val level: Int
)
