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

/** How long [time] is ago, in few letters, as this system says it: "5 min. ago", "Yesterday". At least a minute. */
expect fun timeAgo(time: Long, now: Long): String

/** "Today, 21:40", or the date and the time. */
expect fun dayAndTime(time: Long): String

/** "21:40" today, "Sunday" within a week, or "12 Dec". */
expect fun shortTime(time: Long): String
