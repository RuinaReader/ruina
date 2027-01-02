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

package org.eu.nl.syu.yareader.ui

import java.lang.ref.WeakReference
import org.eu.nl.syu.yareader.ui.resources.Res
import org.eu.nl.syu.yareader.ui.resources.allStringResources
import org.junit.Assert.assertNull
import org.junit.Test

class TextsMemoryTest {
    /** The opening book asks for a text on a thread that knows its window. */
    @Test
    fun whoAsksForATextIsForgotten() {
        val asked = ask()
        repeat(50) {
            System.gc()
            if (asked.get() == null) return
            Thread.sleep(20)
        }
        assertNull(asked.get())
    }

    private fun ask(): WeakReference<Any> {
        val window = Any()
        // No other test has asked for all of them
        val thread = object : Thread() {
            val known = window
            override fun run() = Res.allStringResources.values.forEach { textOf(it) }
        }
        thread.start()
        thread.join()
        return WeakReference(window)
    }
}
