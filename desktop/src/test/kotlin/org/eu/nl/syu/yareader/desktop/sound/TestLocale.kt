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

package org.eu.nl.syu.yareader.desktop.sound

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT

internal object TestLocale {
    /** Any language but C makes libmpv refuse a new player. */
    fun useSystemNumbers() {
        val linker = Linker.nativeLinker()
        val function = linker.downcallHandle(
            linker.defaultLookup().find("setlocale").orElseThrow(), FunctionDescriptor.of(ADDRESS, JAVA_INT, ADDRESS)
        )
        Arena.ofConfined().use { arena ->
            for (name in listOf("ru_RU.UTF-8", "de_DE.UTF-8", "en_US.UTF-8")) {
                if (function.invoke(1, arena.allocateFrom(name)) as MemorySegment != MemorySegment.NULL) return
            }
        }
    }
}
