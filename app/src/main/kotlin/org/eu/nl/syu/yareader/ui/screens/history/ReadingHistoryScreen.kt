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

import android.annotation.SuppressLint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitBookReadingHistory
import org.eu.nl.syu.yareader.db.awaitDeleteReadingSessionsByBookAndDay
import org.eu.nl.syu.yareader.db.awaitFindBooks
import org.eu.nl.syu.yareader.db.awaitGlobalReadingHistory
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.ReadingSession
import org.eu.nl.syu.yareader.ui.components.statusBarScaffoldContentWindowInsets
import org.eu.nl.syu.yareader.ui.components.statusBarTopAppBarWindowInsets
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.ui.theme.LocalIsDarkTheme
import org.jetbrains.compose.resources.stringResource

data class DayStats(val label: String, val dayStart: Long, val segments: List<Pair<Long, Long>>)

class CombinedSession(
    val bookId: Long,
    val dayLabel: String,
    val duration: Long,
    val lastStartTime: Long
)

/** Bookcloth, in an order in which neighbours can be told apart without seeing red or green. */
private val CLOTHS = listOf(0xFF008F99, 0xFFB8452F, 0xFF3A5FAE, 0xFFBF7F12, 0xFF7B4B9E, 0xFF2F8054).map { Color(it) }
private val CLOTHS_DARK = listOf(0xFF00A0AC, 0xFFD0634B, 0xFF5F82D6, 0xFFC08A2B, 0xFF9A6BC4, 0xFF3F9A68).map { Color(it) }

/** A colour for each book that was read in the week; there are more books than colours only in very busy weeks. */
@Composable
private fun rememberCloths(week: List<DayStats>): (Long) -> Color {
    val cloths = if (LocalIsDarkTheme.current) CLOTHS_DARK else CLOTHS
    val other = MaterialTheme.colorScheme.outline
    val order = remember(week) { week.flatMap { it.segments }.map { it.first }.distinct() }
    return remember(order, cloths, other) { { id -> cloths.getOrNull(order.indexOf(id)) ?: other } }
}

private fun formatDuration(millis: Long): String {
    val seconds = millis / 1000
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return when {
        h > 0 -> "${h}h ${m}m"
        m > 0 -> "${m}m ${s}s"
        else -> "${s}s"
    }
}

private fun getDayBoundaries(timestamp: Long): Pair<Long, Long> {
    val cal = Calendar.getInstance()
    cal.timeInMillis = timestamp
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    val dayStart = cal.timeInMillis
    val dayEnd = dayStart + 24 * 60 * 60 * 1000L
    return dayStart to dayEnd
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingHistoryScreen(
    dbServiceAccessor: DBServiceAccessor?,
    bookId: Long? = null,
    showIncognitoStrip: Boolean = false,
    onNavigateBack: () -> Unit
) {
    var readingSessions by remember { mutableStateOf<List<ReadingSession>>(emptyList()) }
    var weekOffset by remember { mutableIntStateOf(0) }
    var selectedDayStart by remember { mutableStateOf<Long?>(null) }
    val bookTitleCache = remember { mutableStateMapOf<Long, String>() }
    var sessionToDelete by remember { mutableStateOf<CombinedSession?>(null) }
    val coroutineScope = rememberCoroutineScope()

    val chartData = remember(readingSessions, weekOffset) {
        calculateChartData(readingSessions, weekOffset)
    }

    val cloths = rememberCloths(chartData)

    LaunchedEffect(dbServiceAccessor, bookId) {
        val sessions = when {
            dbServiceAccessor == null -> emptyList()
            bookId != null -> dbServiceAccessor.awaitBookReadingHistory(bookId)
            else -> dbServiceAccessor.awaitGlobalReadingHistory()
        }
        readingSessions = sessions
        selectedDayStart = null
    }

    Scaffold(
        contentWindowInsets = statusBarScaffoldContentWindowInsets(showIncognitoStrip),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.reading_history)) },
                windowInsets = statusBarTopAppBarWindowInsets(showIncognitoStrip),
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    weekOffset--
                    selectedDayStart = null
                }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(Res.string.previous_week))
                }

                Text(
                    text = getWeekDateRangeLabel(weekOffset),
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center
                )

                IconButton(
                    onClick = {
                        if (weekOffset < 0) {
                            weekOffset++
                            selectedDayStart = null
                        }
                    },
                    enabled = weekOffset < 0
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(Res.string.next_week))
                }
            }

            ReadingChart(
                data = chartData,
                clothOf = cloths,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .padding(horizontal = 12.dp)
                    .pointerInput(Unit) {
                        var dragAmount = 0f
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                if (dragAmount > 50f) {
                                    weekOffset--
                                    selectedDayStart = null
                                } else if (dragAmount < -50f) {
                                    if (weekOffset < 0) {
                                        weekOffset++
                                        selectedDayStart = null
                                    }
                                }
                                dragAmount = 0f
                            }
                        ) { change, dragDelta ->
                            dragAmount += dragDelta
                            change.consume()
                        }
                    },
                onDayClick = { dayStats ->
                    selectedDayStart = if (selectedDayStart == dayStats.dayStart) null else dayStats.dayStart
                }
            )

            selectedDayStart?.let { dayStart ->
                val selectedDay = chartData.firstOrNull { it.dayStart == dayStart }
                if (selectedDay != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AssistChip(
                            onClick = {},
                            label = { Text(selectedDay.label) }
                        )
                        TextButton(onClick = { selectedDayStart = null }) {
                            Text(stringResource(Res.string.clear))
                        }
                    }
                }
            }

            val filteredSessions = remember(readingSessions, selectedDayStart, weekOffset) {
                if (selectedDayStart != null) {
                    val dayEnd = selectedDayStart!! + 24 * 60 * 60 * 1000L
                    readingSessions.filter { it.startTime in selectedDayStart!! until dayEnd }
                } else {
                    val (weekStart, weekEnd) = getWeekStartEndMillis(weekOffset)
                    readingSessions.filter { it.startTime in weekStart until weekEnd }
                }
            }
            val displayItems = remember(filteredSessions) { formatSessions(filteredSessions) }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(displayItems) { item ->
                    HistoryItemView(
                        item = item,
                        bookId = bookId,
                        cloth = cloths(item.bookId),
                        bookTitleCache = bookTitleCache,
                        dbServiceAccessor = dbServiceAccessor,
                        onLongPress = { sessionToDelete = item }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 28.dp))
                }
            }
        }

        sessionToDelete?.let { session ->
            AlertDialog(
                onDismissRequest = { sessionToDelete = null },
                title = { Text(stringResource(Res.string.delete_reading_history)) },
                text = { Text(stringResource(Res.string.delete_reading_history_confirm)) },
                confirmButton = {
                    TextButton(onClick = {
                        coroutineScope.launch {
                            val dayBoundaries = getDayBoundaries(session.lastStartTime)
                            val accessor = dbServiceAccessor
                            if (accessor != null && accessor.awaitDeleteReadingSessionsByBookAndDay(
                                    session.bookId,
                                    dayBoundaries.first,
                                    dayBoundaries.second
                                )
                            ) {
                                readingSessions = readingSessions.filterNot { rs ->
                                    rs.bookId == session.bookId &&
                                        rs.startTime >= dayBoundaries.first &&
                                        rs.startTime < dayBoundaries.second
                                }
                            }
                            sessionToDelete = null
                        }
                    }) {
                        Text(stringResource(Res.string.delete))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { sessionToDelete = null }) {
                        Text(stringResource(Res.string.cancel))
                    }
                }
            )
        }
    }
}

@Composable
fun HistoryItemView(
    item: CombinedSession,
    bookId: Long?,
    cloth: Color,
    bookTitleCache: MutableMap<Long, String>,
    dbServiceAccessor: DBServiceAccessor?,
    onLongPress: () -> Unit
) {
    val cachedTitle = bookTitleCache[item.bookId]
    if (bookId == null && cachedTitle == null) {
        LaunchedEffect(item.bookId) {
            val found = dbServiceAccessor?.awaitFindBooks(BookInfo().apply { id = item.bookId })?.firstOrNull()
            bookTitleCache[item.bookId] = found?.title.orEmpty()
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(item) { detectTapGestures(onLongPress = { onLongPress() }) }
            .padding(horizontal = 28.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(width = 10.dp, height = 38.dp).background(cloth, RoundedCornerShape(2.dp)))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                // Nothing for the moment until the title is known
                text = when {
                    bookId != null -> item.dayLabel
                    cachedTitle == null -> ""
                    else -> cachedTitle.ifBlank { stringResource(Res.string.untitled) }
                },
                style = MaterialTheme.typography.titleMedium,
                fontFamily = Literata,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (bookId == null) {
                Text(
                    text = item.dayLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(text = formatDuration(item.duration), style = MaterialTheme.typography.titleSmall)
    }
}

/** The start of the day on which the week begins where the user lives. */
private fun startOfWeek(weekOffset: Int): Calendar = Calendar.getInstance().apply {
    val sinceStart = Math.floorMod(get(Calendar.DAY_OF_WEEK) - firstDayOfWeek, 7)
    add(Calendar.DAY_OF_YEAR, weekOffset * 7 - sinceStart)
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}

private fun calculateChartData(sessions: List<ReadingSession>, weekOffset: Int = 0): List<DayStats> {
    val nameOfDay = SimpleDateFormat("EEE", Locale.getDefault())
    val day = startOfWeek(weekOffset)
    return List(7) {
        val label = nameOfDay.format(day.time)
        val dayStart = day.timeInMillis
        day.add(Calendar.DAY_OF_YEAR, 1)
        val books = sessions.filter { it.startTime in dayStart until day.timeInMillis }
            .groupBy { it.bookId }
            .map { (id, list) -> id to list.sumOf { it.duration } }
        DayStats(label, dayStart, books)
    }
}

private fun getWeekDateRangeLabel(weekOffset: Int): String {
    val dateFormat = SimpleDateFormat("MMM d", Locale.getDefault())
    val start = startOfWeek(weekOffset)
    val end = startOfWeek(weekOffset).apply { add(Calendar.DAY_OF_YEAR, 6) }
    return "${dateFormat.format(start.time)} – ${dateFormat.format(end.time)}"
}

private fun getWeekStartEndMillis(weekOffset: Int): Pair<Long, Long> =
    startOfWeek(weekOffset).timeInMillis to startOfWeek(weekOffset + 1).timeInMillis

@SuppressLint("SimpleDateFormat")
private fun formatSessions(sessions: List<ReadingSession>): List<CombinedSession> {
    val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
    val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    return sessions.groupBy { session ->
        session.bookId.toString() + "_" + dayFormat.format(Date(session.startTime))
    }.map { (_, list) ->
        val first = list.first()
        val dayLabel = dateFormat.format(Date(first.startTime))
        CombinedSession(first.bookId, dayLabel, list.sumOf { it.duration }, list.maxOf { it.startTime })
    }.sortedByDescending { it.lastStartTime }
}

/** What was read each day, as books that lie on a pile: the longer the thicker. */
@Composable
fun ReadingChart(
    data: List<DayStats>,
    clothOf: (Long) -> Color,
    modifier: Modifier = Modifier,
    onDayClick: (DayStats) -> Unit
) {
    if (data.isEmpty()) return
    val longest = remember(data) { data.maxOf { day -> day.segments.sumOf { it.second } } }
    val text = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val shelf = MaterialTheme.colorScheme.outlineVariant
    val description = data.filter { it.segments.isNotEmpty() }
        .joinToString { day -> "${day.label}: ${formatDuration(day.segments.sumOf { it.second })}" }
    Canvas(
        modifier = modifier
            .semantics { contentDescription = description }
            .pointerInput(data) {
                detectTapGestures { tap -> data.getOrNull((tap.x / size.width * data.size).toInt())?.let(onDayClick) }
            }
    ) {
        val slot = size.width / data.size
        val bookWidth = min(slot * .72f, 40.dp.toPx())
        val gap = 2.dp.toPx()
        val labelHeight = 24.dp.toPx()
        val ground = size.height - labelHeight - 4.dp.toPx()
        // Above the highest pile there has to be room for its time
        val height = ground - labelHeight
        drawLine(shelf, Offset(0f, ground), Offset(size.width, ground), 2.dp.toPx())
        data.forEachIndexed { index, day ->
            val center = slot * (index + .5f)
            var top = ground - 1.dp.toPx()
            day.segments.sortedByDescending { it.second }.forEach { (book, duration) ->
                val thickness = max(duration.toFloat() / longest * height, 4.dp.toPx())
                val cloth = clothOf(book)
                val left = center - bookWidth / 2
                val bookHeight = (thickness - gap).coerceAtLeast(gap)
                drawRoundRect(cloth, Offset(left, top - bookHeight), Size(bookWidth, bookHeight), CornerRadius(3.dp.toPx()))
                // The bands across its spine
                if (bookHeight > 10.dp.toPx()) {
                    for (at in floatArrayOf(.16f, .84f)) {
                        drawRect(
                            Color.White.copy(alpha = .38f),
                            Offset(left + bookWidth * at - 1.dp.toPx(), top - bookHeight), Size(2.dp.toPx(), bookHeight)
                        )
                    }
                }
                top -= thickness
            }
            if (day.segments.isNotEmpty()) {
                val time = text.measure(formatDuration(day.segments.sumOf { it.second }), labelStyle, maxLines = 1)
                // A narrow phone has no room for all of them
                if (time.size.width <= slot) {
                    drawText(time, topLeft = Offset(center - time.size.width / 2, top - time.size.height - gap))
                }
            }
            val name = text.measure(day.label, labelStyle, maxLines = 1)
            drawText(name, topLeft = Offset(center - name.size.width / 2, size.height - labelHeight + gap * 2))
        }
    }
}
