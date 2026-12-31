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

import androidx.compose.runtime.Composable
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.eu.nl.syu.yareader.reader.StatsSpan
import org.eu.nl.syu.yareader.reader.StatsSpan.Part
import org.eu.nl.syu.yareader.reader.StatsSpan.Period
import org.eu.nl.syu.yareader.ui.resources.Res
import org.eu.nl.syu.yareader.ui.resources.audio_hours
import org.eu.nl.syu.yareader.ui.resources.reading_time_hours_minutes
import org.eu.nl.syu.yareader.ui.resources.reading_time_minutes
import org.eu.nl.syu.yareader.ui.resources.stats_from_to
import org.eu.nl.syu.yareader.ui.resources.stats_in
import org.eu.nl.syu.yareader.ui.resources.stats_since
import org.jetbrains.compose.resources.stringResource

/** Such as `2 h 14 min`. */
@Composable
fun readingTime(duration: Long): String {
    val minutes = duration / 60_000
    return if (minutes >= 60) stringResource(Res.string.reading_time_hours_minutes, (minutes / 60).toInt(), (minutes % 60).toInt())
    else stringResource(Res.string.reading_time_minutes, minutes.toInt())
}

internal fun formatted(pattern: String, time: Long): String = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(time))

/** The day and its month in the order in which they are written where the user lives. */
internal fun dayOfMonth(time: Long, month: String = "MMMM"): String {
    val usual = (DateFormat.getDateInstance(DateFormat.LONG, Locale.getDefault()) as? SimpleDateFormat)?.toPattern().orEmpty()
    return formatted(if (usual.indexOf('d') < usual.indexOf('M')) "d $month" else "$month d", time)
}

/** Such as `in December 2026`. */
@Composable
internal fun nameOf(span: StatsSpan, first: Long): String = when (span.period) {
    Period.WEEK -> stringResource(Res.string.stats_from_to, dayOfMonth(span.start, "MMM"), dayOfMonth(span.end - 1, "MMM"))
    Period.MONTH -> stringResource(Res.string.stats_in, formatted("LLLL yyyy", span.start))
    Period.YEAR -> stringResource(Res.string.stats_in, formatted("yyyy", span.start))
    Period.ALL -> stringResource(Res.string.stats_since, formatted("LLLL yyyy", first))
}

/** What is written below the piles. Not every day of a month has room for its number. */
internal fun labelsOf(span: StatsSpan): List<String?> = List(span.size) { index ->
    val start = span.borders[index]
    when {
        span.parts == Part.YEAR -> formatted("yyyy", start)
        span.parts == Part.MONTH -> formatted("LLL", start).take(1).uppercase()
        span.period == Period.WEEK -> formatted("EEE", start)
        else -> (index + 1).takeIf { it == 1 || it % 5 == 0 }?.toString()
    }
}

/** What is written above a pile, empty where it would only be in the way. */
@Composable
internal fun timeAbove(span: StatsSpan, duration: Long): String = when {
    duration <= 0 -> ""
    span.period == Period.WEEK -> readingTime(duration)
    span.period == Period.MONTH || duration < 30 * 60_000 -> ""
    else -> stringResource(Res.string.audio_hours, ((duration + 30 * 60_000) / 3_600_000).toInt())
}

/** What a full chart stands for at least, so that a short day looks like a short day. */
internal fun leastTop(span: StatsSpan): Long = 60 * 60_000L * when (span.parts) {
    Part.DAY -> 1
    Part.MONTH -> 4
    Part.YEAR -> 20
}

internal fun hourName(hour: Int): String = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault())
    .format(java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, hour % 24); set(java.util.Calendar.MINUTE, 0) }.time)
