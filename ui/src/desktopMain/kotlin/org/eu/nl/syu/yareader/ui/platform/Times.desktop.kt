/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.ui.platform

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import org.eu.nl.syu.yareader.ui.resources.Res
import org.eu.nl.syu.yareader.ui.resources.time_hours_ago
import org.eu.nl.syu.yareader.ui.resources.time_minutes_ago
import org.eu.nl.syu.yareader.ui.resources.time_today
import org.eu.nl.syu.yareader.ui.resources.time_yesterday
import org.eu.nl.syu.yareader.ui.textOf

actual fun timeAgo(time: Long, now: Long): String {
    val day = dayOf(time)
    return when (ChronoUnit.DAYS.between(day, dayOf(now))) {
        0L -> {
            val minutes = ((now - time) / 60_000).coerceAtLeast(1).toInt()
            if (minutes < 60) textOf(Res.string.time_minutes_ago, minutes) else textOf(Res.string.time_hours_ago, minutes / 60)
        }
        1L -> textOf(Res.string.time_yesterday)
        else -> dateText(day)
    }
}

actual fun dayAndTime(time: Long): String {
    val day = dayOf(time)
    val name = when (ChronoUnit.DAYS.between(day, LocalDate.now())) {
        0L -> textOf(Res.string.time_today)
        1L -> textOf(Res.string.time_yesterday)
        else -> dateText(day)
    }
    return name + ", " + clockText(time)
}

actual fun shortTime(time: Long): String {
    val day = dayOf(time)
    return when (ChronoUnit.DAYS.between(day, LocalDate.now())) {
        0L -> clockText(time)
        in 1L..6L -> day.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
        else -> day.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
    }
}

private fun clockText(time: Long): String {
    val clock = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault())
    return Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(clock)
}

private fun dateText(day: LocalDate) = day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))

private fun dayOf(time: Long): LocalDate = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()
