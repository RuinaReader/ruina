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

import android.text.format.DateUtils
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.image.HasContext

actual fun timeAgo(time: Long, now: Long): String =
    DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()

actual fun dayAndTime(time: Long): String = DateUtils.getRelativeDateTimeString(
    (AppServices.current as HasContext).context, time, DateUtils.DAY_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0
).toString()

actual fun shortTime(time: Long): String = DateUtils.formatDateTime(
    (AppServices.current as HasContext).context, time,
    if (DateUtils.isToday(time)) DateUtils.FORMAT_SHOW_TIME
    else if (System.currentTimeMillis() - time < 6 * DateUtils.DAY_IN_MILLIS) DateUtils.FORMAT_SHOW_WEEKDAY
    else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
)
