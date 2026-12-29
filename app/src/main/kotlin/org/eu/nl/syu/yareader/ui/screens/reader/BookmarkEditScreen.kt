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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.EditField
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ChapterActions
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.stringResource

/** The marked words, and what the reader wants to say about them. */
@Composable
fun BookmarkEditScreen(
    initialBookmark: Bookmark,
    isEditMode: Boolean,
    onClose: () -> Unit,
    onSave: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit
) {
    var type by rememberSaveable { mutableIntStateOf(initialBookmark.type) }
    var comment by rememberSaveable { mutableStateOf(initialBookmark.commentText.orEmpty()) }
    var isDeleting by remember { mutableStateOf(false) }
    fun edited() = Bookmark(initialBookmark).also {
        it.type = type
        it.setCommentText(comment)
    }

    ChapterScreen(
        title = stringResource(if (isEditMode) Res.string.bookmark_edit_title else Res.string.bookmark_add_new),
        onBack = onClose,
        bar = { ChapterActions(stringResource(Res.string.save), onAction = { onSave(edited()) }, onCancel = onClose) }
    ) {
        item {
            Column(
                modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                initialBookmark.posText?.trim()?.ifEmpty { null }?.let { MarkedWords(it) }
                EditField(stringResource(Res.string.bookmark_note), comment, { comment = it }, lines = 3..10)
                val types = listOf(Bookmark.TYPE_COMMENT to Res.string.comment, Bookmark.TYPE_CORRECTION to Res.string.correction)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    types.forEachIndexed { index, (value, label) ->
                        SegmentedButton(
                            selected = type == value,
                            onClick = { type = value },
                            shape = SegmentedButtonDefaults.itemShape(index, types.size),
                            label = { Text(stringResource(label)) }
                        )
                    }
                }
                if (isEditMode) {
                    TextButton(onClick = { isDeleting = true }) {
                        Text(stringResource(Res.string.bookmark_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (isDeleting) {
        AlertDialog(
            onDismissRequest = { isDeleting = false },
            title = { Text(stringResource(Res.string.bookmark_delete_question)) },
            confirmButton = {
                TextButton(onClick = {
                    isDeleting = false
                    onDelete(edited())
                }) { Text(stringResource(Res.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { isDeleting = false }) { Text(stringResource(Res.string.cancel)) } }
        )
    }
}

@Composable
private fun MarkedWords(text: String) {
    val ribbon = MaterialTheme.colorScheme.primary
    Text(
        text = text,
        modifier = Modifier
            .drawBehind { drawRect(ribbon, size = Size(3.dp.toPx(), size.height)) }
            .padding(start = 18.dp, top = 2.dp, bottom = 2.dp),
        style = TextStyle(fontFamily = Literata, fontStyle = FontStyle.Italic, fontSize = 19.sp, lineHeight = 28.sp),
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 12,
        overflow = TextOverflow.Ellipsis
    )
}
