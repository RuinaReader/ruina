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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.audio.AudioLibrary
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.effectiveDisplayName
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.playback.AudioPlayer
import org.eu.nl.syu.yareader.ui.components.book.BookColors
import org.eu.nl.syu.yareader.ui.components.book.LiftIndication
import org.eu.nl.syu.yareader.ui.components.tape.CASE_RATIO
import org.eu.nl.syu.yareader.ui.components.tape.Cassette
import org.eu.nl.syu.yareader.ui.components.tape.rememberTapeLook
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.BookSectionTitle
import org.eu.nl.syu.yareader.ui.components.book.Endpaper
import org.eu.nl.syu.yareader.ui.theme.BookTheme
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** The shelf with the cassettes, and on top the one that is heard now. */
@OptIn(ExperimentalMaterialApi::class)
@Composable
fun AudiobooksScreen(onOpenAudiobook: (Long) -> Unit, onOpenPlayer: (Long) -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AudioLibrary.open(context) }
    val books by AudioLibrary.books.collectAsState()
    val isScanning by AudioLibrary.isScanning.collectAsState()
    val refresh = rememberPullRefreshState(isScanning, onRefresh = { AudioLibrary.rescan(context) })

    BoxWithConstraints(modifier = Modifier.fillMaxSize().pullRefresh(refresh)) {
        val isWide = maxWidth >= 600.dp
        val side = if (isWide) 32.dp else 18.dp
        val shown = books
        when {
            shown == null -> Unit
            shown.isEmpty() -> NoAudiobooks(isScanning, onLookAgain = { AudioLibrary.rescan(context) })
            else -> {
                val now by AudioPlayer.now.collectAsState()
                val current = shown.firstOrNull { it.id == now?.book?.id }
                    ?: shown.filter { it.progress != null && !isHeard(it.heardShare()) }.maxByOrNull { it.progress?.updatedAt ?: 0L }
                val shelves = remember(shown) { shelves(shown) }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (isWide) 132.dp else 100.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = side, end = side, bottom = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (isWide) 28.dp else 18.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    if (current != null) {
                        item(key = "current", span = { GridItemSpan(maxLineSpan) }) {
                            CurrentTape(current, isWide, side, onOpenPlayer = {
                                if (now?.book?.id != current.id) AudioPlayer.open(context, current)
                                current.id?.let(onOpenPlayer)
                            })
                        }
                    }
                    for ((name, tapes) in shelves) {
                        if (shelves.size > 1 || name != null) {
                            item(key = "shelf $name", span = { GridItemSpan(maxLineSpan) }) {
                                BookSectionTitle(name ?: stringResource(Res.string.audio_single_books), Modifier.padding(top = 14.dp))
                            }
                        } else if (current == null) {
                            item(key = "top", span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.padding(top = 2.dp)) }
                        }
                        items(tapes, key = { it.id ?: it.folderPath }, contentType = { "tape" }) { book ->
                            ShelfTape(book, isWide, onClick = { book.id?.let(onOpenAudiobook) })
                        }
                    }
                }
            }
        }
        PullRefreshIndicator(refreshing = isScanning && shown != null, state = refresh, modifier = Modifier.align(Alignment.TopCenter))
    }
}

/** The series by name, and then what stands on its own. */
private fun shelves(books: List<AudiobookInfo>): List<Pair<String?, List<AudiobookInfo>>> {
    val series = books.filter { it.series != null }.groupBy { it.series?.effectiveDisplayName().orEmpty() }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
    val single = books.filter { it.series == null }
    return series.map { (name, tapes) -> name to tapes } + listOfNotNull(single.takeIf { it.isNotEmpty() }?.let { null to it })
}

@Composable
private fun CurrentTape(book: AudiobookInfo, isWide: Boolean, side: Dp, onOpenPlayer: () -> Unit) {
    val width = if (isWide) 330.dp else 190.dp
    val look by rememberTapeLook(book, with(LocalDensity.current) { SHELF_WIDTH.roundToPx() })
    val now by AudioPlayer.now.collectAsState()
    val position by AudioPlayer.position.collectAsState()
    val playing = now?.takeIf { it.book.id == book.id }
    val chapters = remember(book) { book.orderedChapters() }
    val share = if (playing != null) heardShare(playing.chapters, playing.index, position) else book.heardShare()
    val left = (chapters.sumOf { it.durationMs } * (1f - share)).toLong()
    BookTheme(look?.colors?.let { BookTint(it.ground, it.accent) }) {
        // From edge to edge, although the shelf has margins
        Box(
            modifier = Modifier.layout { measurable, constraints ->
                val past = side.roundToPx()
                val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + past * 2, maxWidth = constraints.maxWidth + past * 2))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-past, 0) }
            }
        ) {
            Endpaper(look?.colors?.marble, look?.colors?.seed ?: 0f, strength = .34f, modifier = Modifier.matchParentSize())
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = side, vertical = if (isWide) 40.dp else 26.dp),
                horizontalArrangement = Arrangement.spacedBy(if (isWide) 40.dp else 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Cassette(
                    look, book.title, book.artist.orEmpty(), length = spokenTime(chapters.sumOf { it.durationMs }), heard = { share },
                    isPlaying = playing?.isPlaying == true && !playing.isWaiting,
                    modifier = Modifier.width(width).clickable(remember { MutableInteractionSource() }, LiftIndication, role = Role.Button, onClick = onOpenPlayer)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = if (isWide) 24.sp else 18.sp, lineHeight = if (isWide) 30.sp else 23.sp),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (left > 0) {
                        Text(
                            text = stringResource(Res.string.audio_left, spokenTime(left)),
                            modifier = Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(onClick = onOpenPlayer, modifier = Modifier.padding(top = 14.dp), shape = MaterialTheme.shapes.small) {
                        Text(
                            stringResource(if (playing?.isPlaying == true) Res.string.audio_show_player else Res.string.audio_continue),
                            style = MaterialTheme.typography.titleMedium, maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfTape(book: AudiobookInfo, isWide: Boolean, onClick: () -> Unit) {
    val density = LocalDensity.current
    val widthPx = with(density) { (if (isWide) 160.dp else 120.dp).roundToPx() }
    val look by rememberTapeLook(book, widthPx)
    val shown = remember(book.id) { Animatable(if (look == null) 0f else 1f) }
    LaunchedEffect(look != null) { if (look != null) shown.animateTo(1f, tween(180)) }
    val heard = remember(book) { book.heardShare() }
    val blank = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(
        modifier = Modifier
            .clickable(remember { MutableInteractionSource() }, LiftIndication, role = Role.Button, onClick = onClick)
            .drawWithCache {
                val front = Size(size.width, size.width / CASE_RATIO)
                val shade = Brush.verticalGradient(listOf(Color.Black.copy(alpha = .34f), Color.Transparent), front.height, front.height + 12.dp.toPx())
                onDrawBehind {
                    drawRect(shade, Offset(2.dp.toPx(), front.height), Size(front.width - 4.dp.toPx(), 12.dp.toPx()))
                    val tape = look
                    if (shown.value < 1f) drawRect(blank, size = front)
                    if (tape == null) return@onDrawBehind
                    drawImage(tape.case, dstOffset = IntOffset.Zero, dstSize = IntSize(front.width.roundToInt(), front.height.roundToInt()), alpha = shown.value)
                    // How far it has been heard, along the lower edge of the case
                    if (heard > 0f) {
                        val line = 5.dp.toPx()
                        drawRect(Color.Black.copy(alpha = .6f), Offset(0f, front.height - line), Size(front.width, line), alpha = shown.value)
                        drawRect(Color(tape.colors.accent), Offset(0f, front.height - line), Size(front.width * heard, line), alpha = shown.value)
                    }
                }
            }
            .layout { measurable, constraints ->
                val text = measurable.measure(constraints)
                val top = (constraints.maxWidth / CASE_RATIO).roundToInt() + 14.dp.roundToPx()
                layout(constraints.maxWidth, top + maxOf(text.height, 62.dp.roundToPx())) { text.place(0, top) }
            }
    ) {
        Text(
            text = book.title,
            style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 19.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val below = book.artist?.trim().orEmpty()
        if (below.isNotEmpty()) {
            Text(below, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NoAudiobooks(isScanning: Boolean, onLookAgain: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Endpaper(BookColors.HOUSE.marble, 2f, strength = .3f, modifier = Modifier.matchParentSize())
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Cassette(null, stringResource(Res.string.audio_empty_tape), "", heard = { 0f }, isPlaying = isScanning, modifier = Modifier.width(250.dp))
            Text(
                text = stringResource(Res.string.audiobooks_empty_title),
                modifier = Modifier.padding(top = 34.dp),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(Res.string.audiobooks_empty_message),
                modifier = Modifier.padding(top = 10.dp).widthIn(max = 420.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(onClick = onLookAgain, enabled = !isScanning, modifier = Modifier.padding(top = 24.dp), shape = MaterialTheme.shapes.small) {
                Text(stringResource(if (isScanning) Res.string.audio_looking else Res.string.audio_look_again), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

private val SHELF_WIDTH = 160.dp
