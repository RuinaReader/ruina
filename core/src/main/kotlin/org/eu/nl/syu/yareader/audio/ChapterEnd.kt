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

package org.eu.nl.syu.yareader.audio

/**
 * Whether a chapter that has stopped by itself was heard to its end.
 *
 * A file that was cut off ends exactly like a complete one, so only the place tells them apart. The duration may be
 * wrong too: past it is fine, and if it isn't known nothing speaks against the chapter.
 */
fun isChapterComplete(positionMillis: Long, durationMillis: Long?): Boolean {
    if (durationMillis == null || durationMillis <= 0) return true
    // Durations are often estimates, more so in long files. In a very short one that must not excuse everything
    val tolerance = (durationMillis / 100).coerceIn(3_000L, 30_000L).coerceAtMost(durationMillis / 2)
    return positionMillis >= durationMillis - tolerance
}
