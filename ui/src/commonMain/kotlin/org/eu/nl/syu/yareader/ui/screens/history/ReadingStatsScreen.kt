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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitBookReadingHistory
import org.eu.nl.syu.yareader.db.awaitDeleteReadingSessionsByBookAndDay
import org.eu.nl.syu.yareader.db.awaitGlobalReadingHistory
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.BookReading
import org.eu.nl.syu.yareader.reader.ReadingSession
import org.eu.nl.syu.yareader.reader.ReadingStats
import org.eu.nl.syu.yareader.reader.StatsSpan
import org.eu.nl.syu.yareader.reader.StatsSpan.Part
import org.eu.nl.syu.yareader.reader.StatsSpan.Period
import org.eu.nl.syu.yareader.ui.components.MessageDialog
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.ui.components.book.BookLooks
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.components.book.FlatBook
import org.eu.nl.syu.yareader.ui.components.book.rememberBookLook
import org.eu.nl.syu.yareader.ui.icons.Icons
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** More of them aren't looked at for the colours of the charts: they would only be thin lines. */
private const val MOST_COLOURS = 80

private val COVER_WIDTH = 34.dp

/** The sittings of all books, or those of one. Null until they are loaded. */
@Composable
internal fun rememberSessions(library: LibraryAccess?, book: Long? = null) =
    produceState<List<ReadingSession>?>(null, library, book) {
        value = when {
            library == null -> return@produceState
            book != null -> library.awaitBookReadingHistory(book)
            else -> library.awaitGlobalReadingHistory()
        }
    }

/**
 * How much was read, what, how fast and when.
 *
 * @param books all books of the library.
 * @param book the only one this is about, null for all of them.
 */
@Composable
fun ReadingStatsScreen(
    library: LibraryAccess?,
    books: List<BookInfo>,
    covers: BookCovers?,
    book: Long?,
    firstPeriod: Period,
    showIncognitoStrip: Boolean,
    onShowBook: (BookInfo) -> Unit,
    onShowRewind: (year: Int) -> Unit,
    onBack: () -> Unit
) {
    val loaded by rememberSessions(library, book)
    var deleted by remember { mutableStateOf(emptySet<Long>()) }
    val sessions = remember(loaded, deleted) { loaded?.filterNot { it.id in deleted } }
    val now = remember { System.currentTimeMillis() }
    var period by rememberSaveable { mutableStateOf(if (book != null) Period.ALL else firstPeriod) }
    // Any time in what is looked at
    var time by rememberSaveable { mutableLongStateOf(now) }
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    val byId = remember(books) { books.associateBy { it.id } }
    val first = remember(sessions) { sessions?.minOfOrNull { it.startTime } ?: now }
    val span = remember(period, time, first) { StatsSpan.of(period, time, first) }
    val stats by produceState<ReadingStats?>(null, span, sessions, books) {
        value = withContext(Dispatchers.Default) { sessions?.let { ReadingStats(span, it, ReadingStats.finishedBooks(books, it)) } }
    }
    val coverWidth = with(LocalDensity.current) { COVER_WIDTH.roundToPx() }
    val cloths = rememberCloths(remember(stats, byId) { stats?.books.orEmpty().take(MOST_COLOURS).mapNotNull { byId[it.book] } }, covers, coverWidth)
    val scope = rememberCoroutineScope()

    fun show(newPeriod: Period, newTime: Long) {
        period = newPeriod
        time = minOf(newTime, now)
        chosen = null
    }

    // At the end of it, so that a shorter period begins with what is newest
    fun showLater() = show(period, StatsSpan.of(period, span.end).end - 1)

    fun delete(reading: BookReading, day: Long, dayEnd: Long) {
        val title = byId[reading.book]?.title?.ifBlank { null } ?: textOf(Res.string.untitled)
        MessageDialog(textOf(Res.string.delete_reading_history), textOf(Res.string.delete_reading_history_confirm, title, dayOfMonth(day))).apply {
            setButton(MessageDialog.StandardButtons.Cancel)
            setButton(MessageDialog.StandardButtons.Yes) {
                scope.launch {
                    if (library?.awaitDeleteReadingSessionsByBookAndDay(reading.book, day, dayEnd) == true) {
                        deleted = deleted + sessions.orEmpty().filter { it.bookId == reading.book && it.startTime in day until dayEnd }.map { it.id }
                    }
                }
            }
        }.showDialog()
    }

    val title = book?.let { byId[it]?.title?.ifBlank { null } } ?: stringResource(Res.string.reading_history)
    ChapterScreen(title, onBack, showIncognitoStrip = showIncognitoStrip) {
        item(key = "period") { Periods(period) { show(it, time) } }
        // What is shown stays until the next one is ready
        val shown = stats ?: return@ChapterScreen
        val day = chosen?.takeIf { shown.span == span && span.parts == Part.DAY }
        item(key = "time") {
            Total(
                time = if (day == null) shown.time else shown.piles[day].sumOf { it.time },
                place = when {
                    day != null -> formatted("EEEE", span.borders[day]) + ", " + dayOfMonth(span.borders[day])
                    shown.days == 0 -> nameOf(shown.span, first)
                    else -> nameOf(shown.span, first).let { pluralStringResource(Res.plurals.stats_on_days, shown.days, it, shown.days) }
                },
                onEarlier = if (period == Period.ALL || span.start <= first) null else ({ show(period, span.start - 1) }),
                onLater = if (period == Period.ALL || span.end > now) null else ({ showLater() }),
                hasWays = period != Period.ALL
            )
        }
        item(key = "chart") {
            val times = shown.piles.map { pile -> timeAbove(shown.span, pile.sumOf { it.time }) }
            val description = shown.piles.mapIndexedNotNull { index, pile ->
                if (pile.isEmpty()) null else "${nameOfPart(shown.span, index)}: ${readingTime(pile.sumOf { it.time })}"
            }.joinToString()
            BookPiles(
                shown.piles, remember(shown.span) { labelsOf(shown.span) }, times, leastTop(shown.span), cloths, description,
                modifier = Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp).height(200.dp).pointerInput(span, first) {
                    var moved = 0f
                    detectHorizontalDragGestures(onDragStart = { moved = 0f }, onDragEnd = {
                        if (period != Period.ALL && moved > 48.dp.toPx() && span.start > first) show(period, span.start - 1)
                        if (period != Period.ALL && moved < -48.dp.toPx() && span.end <= now) showLater()
                    }) { change, by ->
                        moved += by
                        change.consume()
                    }
                },
                chosen = day,
                onChoose = { index ->
                    when {
                        shown.span != span || span.borders[index] > now -> Unit
                        span.parts == Part.DAY -> chosen = index.takeIf { it != chosen && shown.piles[it].isNotEmpty() }
                        else -> show(if (span.parts == Part.MONTH) Period.MONTH else Period.YEAR, span.borders[index + 1] - 1)
                    }
                }
            )
        }
        if (day != null) {
            items(shown.piles[day], key = { "day ${it.book}" }) { reading ->
                BookRow(byId[reading.book], reading, covers, coverWidth, onShowBook, onDelete = { delete(reading, span.borders[day], span.borders[day + 1]) })
            }
            return@ChapterScreen
        }
        val rewind = if (book == null && shown.span.period == Period.YEAR) yearToLookBackOn(shown.span, now, sessions.orEmpty()) else null
        if (rewind != null) item(key = "rewind") { YearRow(rewind.toString()) { onShowRewind(rewind) } }
        if (shown.time == 0L) return@ChapterScreen
        item(key = "read") {
            ChapterSection(stringResource(Res.string.stats_what_you_read))
            if (book == null && shown.finished.isNotEmpty()) Fact(stringResource(Res.string.stats_finished), shown.finished.size.toString())
            shown.words?.takeIf { it > 0 }?.let { Fact(stringResource(Res.string.stats_words), NumberFormat.getIntegerInstance().format(it)) }
            Fact(stringResource(Res.string.stats_longest), readingTime(shown.longest))
            if (shown.daysInARow > 1) Fact(stringResource(Res.string.stats_days_in_a_row), shown.daysInARow.toString())
        }
        shown.pace?.let { pace -> item(key = "speed") { Speed(pace, shown) } }
        item(key = "hours") {
            ChapterSection(stringResource(Res.string.stats_time_of_day))
            val most = shown.hours.indices.maxBy { shown.hours[it] }
            HoursOfDay(
                shown.hours, ::hourName, stringResource(Res.string.rewind_hours, hourName(most), hourName(most + 1)),
                Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp).height(96.dp)
            )
        }
        if (book == null) {
            item(key = "books") { ChapterSection(stringResource(Res.string.stats_books)) }
            items(shown.books, key = { it.book }) { BookRow(byId[it.book], it, covers, coverWidth, onShowBook) }
        }
    }
}

/** The year of [span] once it is almost over, and in the January after it still that one. */
private fun yearToLookBackOn(span: StatsSpan, now: Long, sessions: List<ReadingSession>): Int? {
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val month = today.get(Calendar.MONTH)
    val looked = when {
        span.end <= now || month == Calendar.DECEMBER -> span
        month == Calendar.JANUARY -> StatsSpan.of(Period.YEAR, span.start - 1)
        else -> return null
    }
    if (sessions.none { it.startTime in looked }) return null
    return today.apply { timeInMillis = looked.start }.get(Calendar.YEAR)
}

private fun nameOfPart(span: StatsSpan, index: Int): String = span.borders[index].let {
    when (span.parts) {
        Part.DAY -> dayOfMonth(it)
        Part.MONTH -> formatted("LLLL", it)
        Part.YEAR -> formatted("yyyy", it)
    }
}

@Composable
private fun Periods(period: Period, onChange: (Period) -> Unit) {
    val names = listOf(
        Period.WEEK to Res.string.stats_week, Period.MONTH to Res.string.stats_month,
        Period.YEAR to Res.string.stats_year, Period.ALL to Res.string.stats_all
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN)) {
        names.forEachIndexed { index, (value, name) ->
            SegmentedButton(
                selected = value == period, onClick = { onChange(value) }, shape = SegmentedButtonDefaults.itemShape(index, names.size), icon = {},
                label = { Text(stringResource(name), maxLines = 1, softWrap = false) }
            )
        }
    }
}

@Composable
private fun Total(time: Long, place: String, onEarlier: (() -> Unit)?, onLater: (() -> Unit)?, hasWays: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN - 12.dp, top = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(readingTime(time), style = MaterialTheme.typography.displaySmall, maxLines = 1)
            Text(place, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (hasWays) {
            IconButton(onClick = { onEarlier?.invoke() }, enabled = onEarlier != null) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(Res.string.stats_previous))
            }
            IconButton(onClick = { onLater?.invoke() }, enabled = onLater != null) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(Res.string.stats_next))
            }
        }
    }
}

@Composable
private fun Fact(name: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN).heightIn(min = 44.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = Literata, fontSize = 18.sp))
    }
    HorizontalDivider(Modifier.padding(horizontal = CHAPTER_MARGIN), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
}

@Composable
private fun Speed(pace: Int, stats: ReadingStats) {
    ChapterSection(stringResource(Res.string.stats_speed))
    Row(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(pace.toString(), modifier = Modifier.alignByBaseline(), style = MaterialTheme.typography.displaySmall)
        Text(
            stringResource(Res.string.stats_words_a_minute), modifier = Modifier.alignByBaseline(),
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (stats.paces.count { it != null } >= 3) {
        val description = stats.paces.mapIndexedNotNull { index, own -> own?.let { "${nameOfPart(stats.span, index)}: $it" } }.joinToString()
        PaceLine(
            stats.paces, labelsOf(stats.span), description,
            Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp).height(130.dp)
        )
    }
}

@Composable
private fun BookRow(
    book: BookInfo?, reading: BookReading, covers: BookCovers?, coverWidth: Int, onShow: (BookInfo) -> Unit, onDelete: (() -> Unit)? = null
) {
    val look = if (book == null) null else rememberBookLook(book, covers, coverWidth).value
    val time = readingTime(reading.time)
    ObjectRow(
        look, book?.title?.ifBlank { null } ?: stringResource(Res.string.untitled),
        reading.pace?.let { stringResource(Res.string.stats_time_and_speed, time, it) } ?: time,
        onClick = { book?.let(onShow) }
    ) {
        if (onDelete != null) IconButton(onClick = onDelete) {
            Icon(Icons.Outlined.Delete, contentDescription = stringResource(Res.string.delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The book of a year, see [rememberYearBook]. */
@Composable
private fun YearRow(year: String, onClick: () -> Unit) {
    val look = rememberYearBook(year, with(LocalDensity.current) { COVER_WIDTH.roundToPx() * 4 })
    Box(Modifier.padding(top = 12.dp)) {
        ObjectRow(look, stringResource(Res.string.rewind_title), year, onClick) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A book with the number of a year on its cover. Every year has another binding. */
@Composable
internal fun rememberYearBook(year: String, width: Int): BookLook? {
    val name = stringResource(Res.string.rewind_title)
    return produceState<BookLook?>(null, year, name, width) {
        value = BookLooks.bound(BookInfo().apply { title = year; authors = setOf(name) }, width)
    }.value
}

@Composable
private fun ObjectRow(look: BookLook?, title: String, text: String, onClick: () -> Unit, end: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN - 12.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Covers differ in height, the rows don't
        Box(Modifier.width(COVER_WIDTH).height(COVER_WIDTH * 1.6f), contentAlignment = Alignment.Center) { FlatBook(look, readFraction = null) }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontFamily = Literata, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        end()
    }
}
