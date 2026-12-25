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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudioLibrary
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.playback.AudioPlayer
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.tape.rememberTapeLook
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ChapterActions
import org.eu.nl.syu.yareader.ui.theme.BookTheme
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.eu.nl.syu.yareader.ui.theme.Literata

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
    var held by remember { mutableStateOf<String?>(null) }
    // How far the finger has carried the chapter away from its present place in the list
    var offset by remember { mutableFloatStateOf(0f) }
    val isChanged = chapters != before

    fun move(from: Int, to: Int) {
        if (from !in chapters.indices || to !in chapters.indices || from == to) return
        chapters = chapters.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun save() {
        scope.launch {
            val latest = AudioLibrary.find(context, book.id ?: return@launch) ?: return@launch
            if (!AudioLibrary.reorder(context, latest, chapters.map { it.uri })) return@launch
            // The player has the old order
            if (AudioPlayer.now.value?.book?.id == book.id) {
                val isPlaying = AudioPlayer.now.value?.isPlaying == true
                AudioLibrary.find(context, book.id)?.let { AudioPlayer.open(context, it, play = isPlaying) }
            }
            onBack()
        }
    }

    fun leave() = if (isChanged) asksToSave = true else onBack()

    /** Changes places with the neighbour as soon as the chapter covers more than half of it. */
    fun settle() {
        val key = held ?: return
        val shown = list.layoutInfo.visibleItemsInfo
        val item = shown.firstOrNull { it.key == key } ?: return
        val middle = item.offset + offset + item.size / 2f
        val other = shown.firstOrNull { it.key != key && it.key is String && it.contentType == CHAPTER && middle > it.offset && middle < it.offset + it.size } ?: return
        val from = chapters.indexOfFirst { it.uri == key }
        val to = chapters.indexOfFirst { it.uri == other.key }
        val isPast = if (to > from) middle > other.offset + other.size / 2f else middle < other.offset + other.size / 2f
        if (!isPast) return
        // The list keeps its first item in place, and must not follow it when that is the one that moves
        val first = list.firstVisibleItemIndex
        val firstOffset = list.firstVisibleItemScrollOffset
        move(from, to)
        offset += item.offset - if (to > from) other.offset + other.size - item.size else other.offset
        list.requestScrollToItem(first, firstOffset)
    }

    LaunchedEffect(held) {
        while (held != null) withFrameNanos { }.also {
            val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == held } ?: return@also
            val top = item.offset + offset
            val room = list.layoutInfo.viewportEndOffset
            val by = when {
                top < room * .12f -> -14f
                top + item.size > room * .9f -> 14f
                else -> return@also
            }
            offset += list.scrollBy(by)
            settle()
        }
    }

    BackHandler(onBack = ::leave)
    if (asksToSave) {
        AlertDialog(
            onDismissRequest = { asksToSave = false },
            title = { Text(stringResource(R.string.book_edit_unsaved_title)) },
            text = { Text(stringResource(R.string.audio_order_unsaved)) },
            confirmButton = {
                TextButton(onClick = {
                    asksToSave = false
                    save()
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.discard_changes)) } }
        )
    }
    BookTheme(look?.colors?.let { BookTint(it.ground, it.accent) }) {
        ChapterScreen(
            title = stringResource(R.string.audiobooks_chapter_order),
            subtitle = stringResource(R.string.audio_order_hint),
            onBack = ::leave,
            showIncognitoStrip = showIncognitoStrip,
            marble = look?.colors?.marble,
            seed = look?.colors?.seed ?: 0f,
            state = list,
            bar = if (!isChanged) null else {
                { ChapterActions(stringResource(R.string.save), onAction = ::save, onCancel = ::leave) }
            }
        ) {
            itemsIndexed(chapters, key = { _, it -> it.uri }, contentType = { _, _ -> CHAPTER }) { index, chapter ->
                val isHeld = held == chapter.uri
                OrderRow(
                    index, chapter,
                    isHeld = isHeld,
                    modifier = if (isHeld) Modifier.zIndex(1f).graphicsLayer { translationY = offset } else Modifier.animateItem(),
                    onHold = {
                        offset = 0f
                        held = chapter.uri
                    },
                    onDrag = {
                        offset += it
                        settle()
                    },
                    onLetGo = {
                        held = null
                        offset = 0f
                    },
                    onMove = { by -> move(index, index + by) }
                )
            }
        }
    }
}

@Composable
private fun OrderRow(
    index: Int,
    chapter: AudioChapter,
    isHeld: Boolean,
    modifier: Modifier,
    onHold: () -> Unit,
    onDrag: (Float) -> Unit,
    onLetGo: () -> Unit,
    onMove: (Int) -> Unit
) {
    val up = stringResource(R.string.audio_move_up)
    val down = stringResource(R.string.audio_move_down)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (isHeld) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.background)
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
        Box(
            modifier = Modifier.size(48.dp).pointerInput(chapter.uri) {
                detectDragGestures(onDragStart = { onHold() }, onDragEnd = onLetGo, onDragCancel = onLetGo) { change, by ->
                    change.consume()
                    onDrag(by.y)
                }
            },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.DragHandle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val CHAPTER = "chapter"
