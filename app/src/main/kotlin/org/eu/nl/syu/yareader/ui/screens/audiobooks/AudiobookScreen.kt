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

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.ui.components.IncognitoButton
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.audio.AudioLibrary
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.playback.AudioPlayer
import org.eu.nl.syu.yareader.ui.components.book.BackButton
import org.eu.nl.syu.yareader.ui.components.book.StatusBarGround
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.components.tape.CASE_RATIO
import org.eu.nl.syu.yareader.ui.components.tape.rememberTapeLook
import org.eu.nl.syu.yareader.ui.screens.library.BookDescription
import org.eu.nl.syu.yareader.ui.screens.library.BookSectionTitle
import org.eu.nl.syu.yareader.ui.screens.library.BookTool
import org.eu.nl.syu.yareader.ui.screens.library.ENDPAPER_TAIL
import org.eu.nl.syu.yareader.ui.screens.library.Endpaper
import org.eu.nl.syu.yareader.ui.theme.BookTheme
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.eu.nl.syu.yareader.ui.theme.Literata

/** The page about an audiobook, like that of any other book. Its chapters can be played from here. */
@Composable
fun AudiobookScreen(
    bookId: Long,
    showIncognitoStrip: Boolean,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onEdit: () -> Unit,
    onOrderChapters: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AudioLibrary.open(context) }
    val books by AudioLibrary.books.collectAsState()
    val book = books?.firstOrNull { it.id == bookId }
    val isWide = LocalConfiguration.current.screenWidthDp >= 600
    val caseWidth = if (isWide) 240.dp else 140.dp
    val side = if (isWide) 40.dp else 20.dp
    val look by rememberTapeLook(book, with(LocalDensity.current) { caseWidth.roundToPx() })
    val now by AudioPlayer.now.collectAsState()

    BookTheme(look?.colors?.let { BookTint(it.ground, it.accent) }) {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val state = rememberLazyListState()
            if (book != null) {
                val chapters = remember(book) { book.orderedChapters() }
                val playing = now?.takeIf { it.book.id == bookId }
                val current = playing?.index ?: book.progress?.chapterIndex
                fun play(chapter: Int?) {
                    AudioPlayer.open(context, book, chapter)
                    onOpenPlayer()
                }
                val share = book.heardShare()
                val action = @Composable { modifier: Modifier ->
                    Column(modifier = modifier) {
                        Button(
                            onClick = { play(if (playing == null && isHeard(share)) 0 else null) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                            enabled = chapters.isNotEmpty(),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = stringResource(
                                    when {
                                        playing?.isPlaying == true -> R.string.audio_show_player
                                        isHeard(share) -> R.string.audio_again
                                        book.progress != null -> R.string.audio_continue
                                        else -> R.string.audio_start
                                    }
                                ),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                            BookTool(Icons.Outlined.Edit, stringResource(R.string.book_edit), onEdit, Modifier.weight(1f))
                            if (chapters.size > 1) {
                                BookTool(Icons.Outlined.SwapVert, stringResource(R.string.audiobooks_chapter_order), onOrderChapters, Modifier.weight(1f))
                            }
                        }
                    }
                }
                val band = (if (isWide) 280.dp else 176.dp) + WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val overlap = if (isWide) 160.dp else 96.dp
                LazyColumn(state = state, modifier = Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 40.dp)) {
                    item {
                        Box {
                            Endpaper(look?.colors?.marble, look?.colors?.seed ?: 0f, modifier = Modifier.fillMaxWidth().height(band + ENDPAPER_TAIL))
                            Row(
                                modifier = Modifier.padding(start = side, end = side, top = band - overlap),
                                horizontalArrangement = Arrangement.spacedBy(if (isWide) 36.dp else 20.dp)
                            ) {
                                Box(modifier = Modifier.width(caseWidth).aspectRatio(CASE_RATIO).shadow(10.dp, RoundedCornerShape(4.dp))) {
                                    look?.let { Image(it.case, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
                                }
                                Column(modifier = Modifier.weight(1f).padding(top = overlap + if (isWide) 24.dp else 14.dp)) {
                                    val size = (if (isWide) 36f else 23f) * if (book.title.length > 38) .78f else 1f
                                    Text(
                                        text = book.title,
                                        style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = size.sp, lineHeight = (size * 1.18f).sp),
                                        maxLines = 5,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
                                    val byline = book.byline()
                                    if (byline.isNotEmpty()) Text(byline, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge, color = quiet)
                                    val total = chapters.sumOf { it.durationMs }
                                    val length = listOfNotNull(
                                        if (total > 0) spokenTime(total) else null,
                                        if (chapters.size > 1) pluralStringResource(R.plurals.audio_chapters, chapters.size, chapters.size) else null,
                                        if (total > 0 && share > 0f && !isHeard(share)) stringResource(R.string.audio_left, spokenTime((total * (1 - share)).toLong())) else null
                                    )
                                    Text(length.joinToString(" · "), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
                                    if (isWide) action(Modifier.padding(top = 22.dp))
                                }
                            }
                        }
                        if (!isWide) action(Modifier.padding(start = side, end = side, top = 24.dp))
                    }
                    item { BookDescription(book.description.orEmpty(), Modifier.padding(start = side, end = side, top = 24.dp)) }
                    if (chapters.size > 1) {
                        item { BookSectionTitle(stringResource(R.string.audio_chapters_title), Modifier.padding(start = side, end = side, top = 30.dp, bottom = 6.dp)) }
                        itemsIndexed(chapters, key = { _, it -> it.uri }, contentType = { _, _ -> "chapter" }) { index, chapter ->
                            AudioChapterRow(
                                chapter, isCurrent = index == current, isPlaying = playing?.isPlaying == true, side = side,
                                // The place in the chapter one is in must not get lost by a tap on it
                                onClick = { play(index.takeIf { it != current }) }
                            )
                        }
                    }
                }
            }
            if (!showIncognitoStrip) StatusBarGround { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0 }
            BackButton(onBack, Modifier.statusBarPaddingIfHidden(showIncognitoStrip).padding(start = side - 8.dp, top = 8.dp))
            IncognitoButton(Modifier.align(Alignment.TopEnd).statusBarPaddingIfHidden(showIncognitoStrip).padding(end = side - 8.dp, top = 8.dp))
        }
    }
}
