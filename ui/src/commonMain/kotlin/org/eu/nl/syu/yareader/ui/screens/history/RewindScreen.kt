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

package org.eu.nl.syu.yareader.ui.screens.history

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.ReadingStats
import org.eu.nl.syu.yareader.reader.StatsSpan
import org.eu.nl.syu.yareader.ui.components.book.BackButton
import org.eu.nl.syu.yareader.ui.components.book.FlatBook
import org.eu.nl.syu.yareader.ui.components.book.rememberBookLook
import org.eu.nl.syu.yareader.ui.components.besideWindowButtons
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.icons.Icons
import org.eu.nl.syu.yareader.ui.platform.hasMouse
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What was read in a year, one page after the other. */
@Serializable
data class RewindRoute(val year: Int)

private enum class RewindPage { COVER, TIME, MOST_READ, FINISHED, SPEED, HOURS }

private val PAGE_WIDTH = 560.dp

@Composable
fun RewindScreen(year: Int, library: LibraryAccess?, books: List<BookInfo>, covers: BookCovers?, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val sessions by rememberSessions(library)
    val loaded by produceState<ReadingStats?>(null, sessions, books, year) {
        val span = StatsSpan.of(StatsSpan.Period.YEAR, Calendar.getInstance().apply { clear(); set(year, Calendar.JULY, 1) }.timeInMillis)
        value = withContext(Dispatchers.Default) { sessions?.let { ReadingStats(span, it, ReadingStats.finishedBooks(books, it)) } }
    }
    val stats = loaded
    val byId = remember(books) { books.associateBy { it.id } }
    val pages = remember(stats, byId) {
        if (stats == null) listOf(RewindPage.COVER) else RewindPage.entries.filter { page ->
            when (page) {
                RewindPage.COVER -> true
                RewindPage.TIME, RewindPage.HOURS -> stats.time > 0
                RewindPage.MOST_READ -> stats.books.firstOrNull()?.let { byId[it.book] } != null
                RewindPage.FINISHED -> stats.finished.any { it in byId }
                RewindPage.SPEED -> stats.paces.count { it != null } >= 2
            }
        }
    }
    val spineWidth = with(LocalDensity.current) { 34.dp.roundToPx() }
    val cloths = rememberCloths(
        remember(stats, byId) { stats?.let { (it.finished + it.books.take(60).map { book -> book.book }).distinct().mapNotNull { id -> byId[id] } }.orEmpty() },
        covers, spineWidth
    )
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun turn(by: Int) {
        val page = pager.targetPage + by
        if (page in pages.indices) scope.launch { pager.animateScrollToPage(page) }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .focusRequester(focus).focusable()
            .onKeyEvent { event ->
                val by = when (event.key) {
                    Key.DirectionRight, Key.PageDown, Key.Spacebar -> 1
                    Key.DirectionLeft, Key.PageUp -> -1
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) turn(by)
                true
            }
    ) {
        Box(Modifier.statusBarPaddingIfHidden(showIncognitoStrip).padding(start = 12.dp, top = 8.dp).besideWindowButtons(12.dp)) { BackButton(onBack) }
        HorizontalPager(
            pager,
            modifier = Modifier.weight(1f).fillMaxWidth().pointerInput(pages) {
                detectTapGestures { tap -> turn(if (tap.x < size.width / 3) -1 else 1) }
            }
        ) { index ->
            val grown = remember { Animatable(0f) }
            val isHere = pager.settledPage == index || pager.targetPage == index
            LaunchedEffect(isHere) { if (isHere) grown.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    modifier = Modifier.widthIn(max = PAGE_WIDTH).fillMaxSize().padding(horizontal = 28.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val page = pages.getOrNull(index)
                    if (page == RewindPage.COVER) YearCover(year)
                    if (stats != null) when (page) {
                        RewindPage.TIME -> Time(stats, cloths) { grown.value }
                        RewindPage.MOST_READ -> MostRead(stats, byId, covers)
                        RewindPage.FINISHED -> Finished(stats, byId, cloths)
                        RewindPage.SPEED -> Speed(stats) { grown.value }
                        RewindPage.HOURS -> Hours(stats) { grown.value }
                        else -> Unit
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().height(56.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (hasMouse) IconButton(onClick = { turn(-1) }, enabled = pager.targetPage > 0) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(Res.string.rewind_previous))
            }
            for (index in pages.indices) {
                val color = if (index == pager.targetPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                Spacer(Modifier.size(7.dp).background(color, CircleShape))
            }
            if (hasMouse) IconButton(onClick = { turn(1) }, enabled = pager.targetPage < pages.lastIndex) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(Res.string.rewind_next))
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text, modifier = Modifier.fillMaxWidth().semantics { heading() }, style = MaterialTheme.typography.headlineLarge,
        fontStyle = FontStyle.Italic, textAlign = TextAlign.Center
    )
}

@Composable
private fun Line(text: String) {
    Text(text, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, fontFamily = Literata, textAlign = TextAlign.Center)
}

/** What a page is about has all the room between its heading and its text, but no more than looks good. */
@Composable
private fun ColumnScope.Picture(height: Int, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(minOf(maxHeight, height.dp)), contentAlignment = Alignment.Center) { content() }
    }
}

/** A cover as large as fits in the room, but not larger than a book. */
@Composable
private fun ColumnScope.BigBook(content: @Composable (width: Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth * .74f, maxHeight * .6f, 300.dp)
        Box(Modifier.width(width)) { content(with(LocalDensity.current) { width.roundToPx() }) }
    }
}

@Composable
private fun ColumnScope.YearCover(year: Int) = BigBook { width -> FlatBook(rememberYearBook(year.toString(), width), readFraction = null) }

@Composable
private fun ColumnScope.Time(stats: ReadingStats, cloths: Cloths, grown: () -> Float) {
    Heading(readingTime(stats.time))
    Picture(440) {
        BookPiles(
            stats.piles, remember(stats) { labelsOf(stats.span) }, stats.piles.map { pile -> timeAbove(stats.span, pile.sumOf { it.time }) },
            leastTop(stats.span), cloths, readingTime(stats.time), Modifier.fillMaxSize(), grown = grown
        )
    }
    val most = stats.piles.indices.maxBy { index -> stats.piles[index].sumOf { it.time } }
    val days = stats.days.coerceAtLeast(1)
    Line(pluralStringResource(Res.plurals.rewind_days, days, days, formatted("LLLL", stats.span.borders[most])))
}

@Composable
private fun ColumnScope.MostRead(stats: ReadingStats, books: Map<Long?, BookInfo>, covers: BookCovers?) {
    val reading = stats.books.first()
    val book = books[reading.book] ?: return
    Heading(stringResource(Res.string.rewind_most_read))
    BigBook { width -> FlatBook(rememberBookLook(book, covers, width).value, readFraction = null) }
    Column {
        Text(
            book.title.orEmpty(), modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        Line(readingTime(reading.time))
    }
}

@Composable
private fun ColumnScope.Finished(stats: ReadingStats, books: Map<Long?, BookInfo>, cloths: Cloths) {
    val finished = remember(stats, books) { stats.finished.mapNotNull { books[it] } }
    val heading = pluralStringResource(Res.plurals.rewind_finished, finished.size, finished.size)
    Heading(heading)
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        BooksOnShelf(finished, cloths, finished.joinToString { it.title.orEmpty() }, Modifier.fillMaxSize())
    }
    val times = stats.finishedAt
    if (times.size > 1) Line(stringResource(Res.string.rewind_first_and_last, dayOfMonth(times.first()), dayOfMonth(times.last())))
}

@Composable
private fun ColumnScope.Speed(stats: ReadingStats, grown: () -> Float) {
    val known = stats.paces.withIndex().filter { it.value != null }
    val (first, last) = known.first() to known.last()
    val change = last.value!! / first.value!!.toFloat()
    // A few words more or less are chance
    Heading(stringResource(if (change > 1.05f) Res.string.rewind_faster else if (change < .95f) Res.string.rewind_slower else Res.string.rewind_speed))
    val text = stringResource(
        Res.string.rewind_speeds, first.value!!, formatted("LLLL", stats.span.borders[first.index]), last.value!!, formatted("LLLL", stats.span.borders[last.index])
    )
    Picture(340) { PaceLine(stats.paces, remember(stats) { labelsOf(stats.span) }, text, Modifier.fillMaxSize(), grown) }
    Line(text)
}

@Composable
private fun ColumnScope.Hours(stats: ReadingStats, grown: () -> Float) {
    val most = stats.hours.indices.maxBy { stats.hours[it] }
    val text = stringResource(Res.string.rewind_hours, hourName(most), hourName(most + 1))
    Heading(stringResource(Res.string.rewind_when))
    Picture(320) { HoursOfDay(stats.hours, ::hourName, text, Modifier.fillMaxSize(), grown) }
    Line(text)
}
