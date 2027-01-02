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

package org.eu.nl.syu.yareader.ui.screens.importexport

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * What the page shows of an import. The import is often over before anybody could read a word, so the page comes after it
 * at a pace of its own. The import knows nothing of that and never waits.
 *
 * @param start how many files were finished when the page was opened
 */
internal class ImportPlayback(private val start: Int = 0) {
    private val names = ArrayList<String>()
    private var nameTime = 0f
    private var restTime = 0f

    /** The files that have been shown as finished, and a part of the next one. */
    private var position by mutableFloatStateOf(start.toFloat())
    private var total by mutableIntStateOf(0)

    // Only these change for whoever composes them, and not with each frame
    val count by derivedStateOf { position.toInt() }
    val percent by derivedStateOf { (share * 100).toInt() }
    val share: Float get() = if (total > 0) (position / total).coerceAtMost(1f) else 0f

    /** A file that goes by. It stays long enough to be read, so most are left out if there are many. */
    var name by mutableStateOf("")
        private set

    /** Nothing will move until the import has got further. */
    var isResting = false
        private set

    /** Called for each finished file, in their order. */
    fun add(name: String) {
        names += name
    }

    /**
     * @param seconds since the last time
     * @param processed the files that are really finished
     * @param current the one that is being read now
     * @return whether it has caught up with the import, and the last number could be seen
     */
    fun advance(seconds: Float, processed: Int, total: Int, current: String): Boolean {
        this.total = total
        val gap = processed - position
        if (gap > 0) {
            val fastest = total / (SHORTEST + PER_FILE * total).coerceAtMost(LONGEST)
            // It slows down gently before it has caught up, but does not crawl
            val speed = (fastest * SLOWING * gap / total).coerceIn(fastest / 4, fastest)
            position = (position + speed * seconds).coerceAtMost(processed.toFloat())
            restTime = 0f
        } else {
            restTime += seconds
        }
        nameTime += seconds
        val next = names.getOrNull(count - start) ?: current.ifEmpty { names.lastOrNull().orEmpty() }
        if (next != name && (name.isEmpty() || nameTime >= NAME_TIME)) {
            name = next
            nameTime = 0f
        }
        val isShown = restTime >= REST_TIME
        isResting = isShown && name == next
        return isShown
    }

    /** Without any movement. */
    fun finish(processed: Int, total: Int) {
        this.total = total
        position = processed.toFloat()
        restTime = REST_TIME
    }

    private companion object {
        // In seconds: how long all files would take at the full speed, which is longer the more there are
        const val SHORTEST = .5f
        const val PER_FILE = .04f
        const val LONGEST = 1.1f

        /** Below a quarter of all files it gets slower. */
        const val SLOWING = 4f
        const val NAME_TIME = .4f
        const val REST_TIME = .25f
    }
}
