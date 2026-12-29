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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudioLibrary
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.playback.AudioPlayer
import org.eu.nl.syu.yareader.ui.components.ListReorder
import org.eu.nl.syu.yareader.ui.components.ReorderHandle
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.rememberListReorder
import org.eu.nl.syu.yareader.ui.components.reorderable
import org.eu.nl.syu.yareader.ui.components.tape.rememberTapeLook
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ChapterActions
import org.eu.nl.syu.yareader.ui.theme.BookTheme
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.stringResource

@Composable
fun ChapterOrderScreen(bookId: Long, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AudioLibrary.open(context) }
    val books by AudioLibrary.books.collectAsState()
    val book = remember(bookId, books != null) { books?.firstOrNull { it.id == bookId } } ?: return
    OrderChapters(book, showIncognitoStrip, onBack)
}

@Composable
private fun OrderChapters(book: AudiobookInfo, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val look by rememberTapeLook(book, with(LocalDensity.current) { 160.dp.roundToPx() })
    val before = remember(book) { book.orderedChapters() }
    var chapters by remember(book) { mutableStateOf(before) }
    var asksToSave by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val isChanged = chapters != before

    fun move(from: Int, to: Int) {
        if (from !in chapters.indices || to !in chapters.indices || from == to) return
        chapters = chapters.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun save() {
        scope.launch {
            val id = book.id ?: return@launch
            val latest = AudioLibrary.find(context, id) ?: return@launch
            if (!AudioLibrary.reorder(context, latest, chapters.map { it.uri })) return@launch
            // The player has the old order
            if (AudioPlayer.now.value?.book?.id == id) {
                val isPlaying = AudioPlayer.now.value?.isPlaying == true
                AudioLibrary.find(context, id)?.let { AudioPlayer.open(context, it, play = isPlaying) }
            }
            onBack()
        }
    }

    fun leave() = if (isChanged) asksToSave = true else onBack()

    val reorder = rememberListReorder(list, CHAPTER) { key, target ->
        move(chapters.indexOfFirst { it.uri == key }, chapters.indexOfFirst { it.uri == target })
    }

    BackHandler(onBack = ::leave)
    if (asksToSave) {
        AlertDialog(
            onDismissRequest = { asksToSave = false },
            title = { Text(stringResource(Res.string.book_edit_unsaved_title)) },
            text = { Text(stringResource(Res.string.audio_order_unsaved)) },
            confirmButton = {
                TextButton(onClick = {
                    asksToSave = false
                    save()
                }) { Text(stringResource(Res.string.save)) }
            },
            dismissButton = { TextButton(onClick = onBack) { Text(stringResource(Res.string.discard_changes)) } }
        )
    }
    BookTheme(look?.colors?.let { BookTint(it.ground, it.accent) }) {
        ChapterScreen(
            title = stringResource(Res.string.audiobooks_chapter_order),
            subtitle = stringResource(Res.string.audio_order_hint),
            onBack = ::leave,
            showIncognitoStrip = showIncognitoStrip,
            marble = look?.colors?.marble,
            seed = look?.colors?.seed ?: 0f,
            state = list,
            bar = if (!isChanged) null else {
                { ChapterActions(stringResource(Res.string.save), onAction = ::save, onCancel = ::leave) }
            }
        ) {
            itemsIndexed(chapters, key = { _, it -> it.uri }, contentType = { _, _ -> CHAPTER }) { index, chapter ->
                OrderRow(index, chapter, reorder, reorderable(reorder, chapter.uri), onMove = { by -> move(index, index + by) })
            }
        }
    }
}

@Composable
private fun OrderRow(
    index: Int,
    chapter: AudioChapter,
    reorder: ListReorder,
    modifier: Modifier,
    onMove: (Int) -> Unit
) {
    val up = stringResource(Res.string.audio_move_up)
    val down = stringResource(Res.string.audio_move_down)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (reorder.isHeld(chapter.uri)) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.background)
            .heightIn(min = 58.dp)
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(up) { onMove(-1); true },
                    CustomAccessibilityAction(down) { onMove(1); true }
                )
            }
            .padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN - 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("${index + 1}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = chapter.title,
            modifier = Modifier.weight(1f),
            style = TextStyle(fontFamily = Literata, fontSize = 17.sp, lineHeight = 23.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        ReorderHandle(reorder, chapter.uri)
    }
}

private const val CHAPTER = "chapter"
