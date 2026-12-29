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

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.db.SearchHistoryItem
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.stringResource

/** The words that were looked up, the last one first. */
@Composable
fun DefinitionHistoryScreen(
    history: List<SearchHistoryItem>,
    onBack: () -> Unit,
    onHistoryClick: (SearchHistoryItem) -> Unit,
    onRemoveItem: (SearchHistoryItem) -> Unit,
    onClearAll: () -> Unit
) {
    var isClearing by remember { mutableStateOf(false) }
    ChapterScreen(
        title = stringResource(Res.string.definition_history_title),
        subtitle = stringResource(if (history.isEmpty()) Res.string.definition_history_empty else Res.string.definition_history_hint),
        onBack = onBack
    ) {
        itemsIndexed(history) { index, item ->
            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = CHAPTER_MARGIN), color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onHistoryClick(item) }
                    .padding(start = CHAPTER_MARGIN, end = 16.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.searchQuery,
                        style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.timeStamp > 0) {
                        Text(
                            text = DateUtils.getRelativeTimeSpanString(item.timeStamp).toString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { onRemoveItem(item) }) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(Res.string.delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (history.isNotEmpty()) {
            item {
                TextButton(onClick = { isClearing = true }, modifier = Modifier.padding(horizontal = CHAPTER_MARGIN - 12.dp, vertical = 16.dp)) {
                    Text(stringResource(Res.string.definition_history_clear), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    if (isClearing) {
        AlertDialog(
            onDismissRequest = { isClearing = false },
            title = { Text(stringResource(Res.string.definition_history_clear)) },
            text = { Text(stringResource(Res.string.are_you_sure_you_want_to_clear_your_search_history_)) },
            confirmButton = {
                TextButton(onClick = {
                    onClearAll()
                    isClearing = false
                }) { Text(stringResource(Res.string.clear), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { isClearing = false }) { Text(stringResource(Res.string.cancel)) } }
        )
    }
}
