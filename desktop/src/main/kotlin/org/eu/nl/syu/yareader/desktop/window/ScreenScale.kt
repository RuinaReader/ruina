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

package org.eu.nl.syu.yareader.desktop.window

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import org.eu.nl.syu.yareader.core.SRLog

/** How much larger than usual the desktop wants programs to draw. Java doesn't know: it says 1 on scaled screens too. */
object ScreenScale {
    private val log = SRLog.create("scale")
    private const val USUAL_DPI = 96f
    private val POSSIBLE = .5f..5f

    /** @return 1 if nothing is known */
    fun read(): Float = scaleOf(
        try {
            readDpi()
        } catch (e: Throwable) {
            log.warn("the scale of the screen isn't known", e)
            null
        }
    )

    internal fun scaleOf(dpi: String?): Float = dpi?.trim()?.toFloatOrNull()?.let { it / USUAL_DPI }?.takeIf { it in POSSIBLE } ?: 1f

    /** The value `Xft.dpi`, which desktops set for programs that draw their own letters. */
    private fun readDpi(): String? = Arena.ofConfined().use { arena ->
        val linker = Linker.nativeLinker()
        val library = SymbolLookup.libraryLookup("libX11.so.6", arena)
        fun function(name: String, type: FunctionDescriptor) = linker.downcallHandle(library.find(name).orElseThrow(), type)
        val display = function("XOpenDisplay", FunctionDescriptor.of(ADDRESS, ADDRESS)).invokeWithArguments(MemorySegment.NULL) as MemorySegment
        if (display == MemorySegment.NULL) return null
        try {
            val value = function("XGetDefault", FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, ADDRESS))
                .invokeWithArguments(display, arena.allocateFrom("Xft"), arena.allocateFrom("dpi")) as MemorySegment
            if (value == MemorySegment.NULL) null else value.reinterpret(MAX_LENGTH).getString(0)
        } finally {
            function("XCloseDisplay", FunctionDescriptor.of(JAVA_INT, ADDRESS)).invokeWithArguments(display)
        }
    }

    private const val MAX_LENGTH = 64L
}
