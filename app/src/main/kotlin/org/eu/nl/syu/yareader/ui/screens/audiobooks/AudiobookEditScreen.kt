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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.audio.AudioLibrary
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.tape.rememberTapeLook
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.EditField
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ChapterActions
import org.eu.nl.syu.yareader.ui.theme.BookTheme
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.jetbrains.compose.resources.stringResource

@Composable
fun AudiobookEditScreen(bookId: Long, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AudioLibrary.open(context) }
    val books by AudioLibrary.books.collectAsState()
    // As it was when the page was opened: the place in the book changes while it is heard
    val book = remember(bookId, books != null) { books?.firstOrNull { it.id == bookId } } ?: return
    EditAudiobook(book, showIncognitoStrip, onBack)
}

@Composable
private fun EditAudiobook(book: AudiobookInfo, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val look by rememberTapeLook(book, with(LocalDensity.current) { 160.dp.roundToPx() })
    var title by rememberSaveable { mutableStateOf(book.title) }
    var author by rememberSaveable { mutableStateOf(book.artist.orEmpty()) }
    var series by rememberSaveable { mutableStateOf(book.series?.displayName.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(book.description.orEmpty()) }
    var asksToSave by rememberSaveable { mutableStateOf(false) }
    val isChanged = title.trim() != book.title || author.trim() != book.artist.orEmpty() || description.trim() != book.description.orEmpty() ||
        series.trim() != book.series?.displayName.orEmpty()

    fun save() {
        scope.launch {
            val latest = AudioLibrary.find(context, book.id ?: return@launch) ?: return@launch
            val isSaved = AudioLibrary.save(
                context,
                latest.copy(
                    title = title.trim().ifEmpty { latest.scannerTitle ?: latest.title },
                    artist = author.trim().ifEmpty { null },
                    description = description.trim().ifEmpty { null },
                    series = latest.series?.copy(displayName = series.trim().ifEmpty { null })
                )
            )
            if (isSaved) onBack()
        }
    }

    fun leave() = if (isChanged) asksToSave = true else onBack()

    BackHandler(onBack = ::leave)
    if (asksToSave) {
        AlertDialog(
            onDismissRequest = { asksToSave = false },
            title = { Text(stringResource(Res.string.book_edit_unsaved_title)) },
            text = { Text(stringResource(Res.string.book_edit_unsaved_message)) },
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
            title = stringResource(Res.string.audio_edit_title),
            onBack = ::leave,
            showIncognitoStrip = showIncognitoStrip,
            marble = look?.colors?.marble,
            seed = look?.colors?.seed ?: 0f,
            bar = if (!isChanged) null else {
                { ChapterActions(stringResource(Res.string.save), onAction = ::save, onCancel = ::leave) }
            }
        ) {
            item {
                Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    EditField(stringResource(Res.string.title), title, { title = it }, trailing = original(title, book.scannerTitle) { title = it })
                    EditField(stringResource(Res.string.author), author, { author = it }, trailing = original(author, book.scannerArtist) { author = it })
                    book.series?.let { known ->
                        EditField(
                            stringResource(Res.string.audiobooks_series_name), series, { series = it },
                            trailing = original(series, known.scannerDisplayName) { series = it }
                        )
                    }
                    EditField(stringResource(Res.string.audiobooks_description), description, { description = it }, lines = 4..12)
                }
            }
        }
    }
}

/** Takes back what the files say, if something else is written there. */
private fun original(value: String, fromFile: String?, onRestore: (String) -> Unit): (@Composable () -> Unit)? {
    if (fromFile.isNullOrBlank() || value.trim() == fromFile.trim()) return null
    return {
        IconButton(onClick = { onRestore(fromFile) }) { Icon(Icons.Outlined.Replay, contentDescription = stringResource(Res.string.audio_restore)) }
    }
}
