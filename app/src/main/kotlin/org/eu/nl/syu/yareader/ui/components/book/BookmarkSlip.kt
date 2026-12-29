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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.stringResource

/** A place in a book that somebody marked: the ribbon, the words that are there, and where that is. */
@Composable
internal fun BookmarkSlip(
    bookmark: Bookmark,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    val ribbon = MaterialTheme.colorScheme.primary
    val rule = MaterialTheme.colorScheme.outlineVariant
    val words = listOf(bookmark.snippetText, bookmark.posText).firstOrNull { !it.isNullOrBlank() }?.trim()
    val chapter = bookmark.titleText?.trim().orEmpty()
    val note = bookmark.commentText?.trim().orEmpty()
    val place = stringResource(Res.string.format_number_percent, bookmark.percent / 100)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .drawBehind {
                val left = 28.dp.toPx()
                val width = 11.dp.toPx()
                val length = 44.dp.toPx()
                drawLine(rule, Offset(left, 0f), Offset(size.width - left, 0f), 1.dp.toPx())
                drawPath(
                    Path().apply {
                        moveTo(left, 0f)
                        lineTo(left + width, 0f)
                        lineTo(left + width, length)
                        lineTo(left + width / 2, length - width * .45f)
                        lineTo(left, length)
                        close()
                    },
                    ribbon
                )
            }
            .padding(start = 58.dp, end = if (onEdit == null && onDelete == null) 28.dp else 8.dp, top = 16.dp, bottom = 18.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = words ?: chapter.ifEmpty { place },
                style = TextStyle(fontFamily = Literata, fontSize = 17.sp, lineHeight = 25.sp),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
            if (note.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.EditNote, contentDescription = null, tint = ribbon, modifier = Modifier.size(20.dp))
                    Text(text = note, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (words != null) {
                Text(
                    text = if (chapter.isEmpty()) place else "$chapter · $place",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onEdit != null || onDelete != null) SlipMenu(onEdit, onDelete)
    }
}

@Composable
private fun SlipMenu(onEdit: (() -> Unit)?, onDelete: (() -> Unit)?) {
    var isOpen by remember { mutableStateOf(false) }
    IconButton(onClick = { isOpen = true }) {
        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(Res.string.more), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            onEdit?.let {
                DropdownMenuItem(text = { Text(stringResource(Res.string.bookmark_edit_title)) }, onClick = { isOpen = false; it() })
            }
            onDelete?.let {
                DropdownMenuItem(text = { Text(stringResource(Res.string.delete)) }, onClick = { isOpen = false; it() })
            }
        }
    }
}

@Composable
internal fun NoBookmarks(message: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Outlined.BookmarkBorder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp)
        )
        Text(
            text = stringResource(Res.string.bookmarks_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            fontFamily = Literata,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
