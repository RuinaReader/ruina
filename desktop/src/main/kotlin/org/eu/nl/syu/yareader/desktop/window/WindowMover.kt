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

import java.awt.Component
import java.awt.event.MouseEvent
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandle
import org.eu.nl.syu.yareader.core.SRLog

/** What of a window follows the mouse, by the numbers of `_NET_WM_MOVERESIZE`. */
enum class WindowGrip(internal val code: Long) {
    TOP_LEFT(0), TOP(1), TOP_RIGHT(2), RIGHT(3), BOTTOM_RIGHT(4), BOTTOM(5), BOTTOM_LEFT(6), LEFT(7), WHOLE(8)
}

/**
 * Asks the desktop to move or resize a window as if its own title bar had been taken hold of. It is smoother than what
 * Java can do, and the window snaps to the edges of the screen like any other.
 *
 * It needs the connection of Java to the screen, because only that can let go of the mouse: Java has to be started with
 * `--add-exports java.desktop/sun.awt=ALL-UNNAMED` and the same for `sun.awt.X11`.
 */
object WindowMover {
    private val log = SRLog.create("mover")

    /** Null if it can't be done here. */
    private val screen: Screen? by lazy {
        try {
            Screen()
        } catch (e: Throwable) {
            log.warn("the window can't be moved by its page", e)
            null
        }
    }

    val isPossible: Boolean get() = screen != null

    /** While the left button is pressed on [component], which belongs to the window [handle]. */
    fun start(component: Component, handle: Long, grip: WindowGrip) {
        try {
            screen?.start(handle, grip) ?: return
        } catch (e: Throwable) {
            log.error("the window can't be moved", e)
            return
        }
        // The button is let go of where Java doesn't see it
        val at = component.mousePosition ?: java.awt.Point()
        component.dispatchEvent(
            MouseEvent(component, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0, at.x, at.y, 0, false, MouseEvent.BUTTON1)
        )
    }

    private class Screen {
        private val linker = Linker.nativeLinker()
        private val library = SymbolLookup.libraryLookup("libX11.so.6", Arena.global())
        private val defaultRootWindow = function("XDefaultRootWindow", JAVA_LONG, ADDRESS)
        private val internAtom = function("XInternAtom", JAVA_LONG, ADDRESS, ADDRESS, JAVA_INT)
        private val queryPointer = function("XQueryPointer", JAVA_INT, ADDRESS, JAVA_LONG, *Array(7) { ADDRESS })
        private val queryTree = function("XQueryTree", JAVA_INT, ADDRESS, JAVA_LONG, *Array(4) { ADDRESS })
        private val ungrabPointer = function("XUngrabPointer", JAVA_INT, ADDRESS, JAVA_LONG)
        private val sendEvent = function("XSendEvent", JAVA_INT, ADDRESS, JAVA_LONG, JAVA_INT, JAVA_LONG, ADDRESS)
        private val flush = function("XFlush", JAVA_INT, ADDRESS)
        private val free = function("XFree", JAVA_INT, ADDRESS)
        private val getProperty = function(
            "XGetWindowProperty", JAVA_INT, ADDRESS, JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_INT, JAVA_LONG, *Array(5) { ADDRESS }
        )

        private val toolkit = Class.forName("sun.awt.SunToolkit")
        private val lock = toolkit.getMethod("awtLock")
        private val unlock = toolkit.getMethod("awtUnlock")
        private val display = MemorySegment.ofAddress(Class.forName("sun.awt.X11.XToolkit").getMethod("getDisplay").invoke(null) as Long)

        private fun function(name: String, result: MemoryLayout, vararg arguments: MemoryLayout): MethodHandle =
            linker.downcallHandle(library.find(name).orElseThrow(), FunctionDescriptor.of(result, *arguments))

        fun start(handle: Long, grip: WindowGrip) {
            lock.invoke(null)
            try {
                Arena.ofConfined().use { it.send(handle, grip) }
            } finally {
                unlock.invoke(null)
            }
        }

        private fun Arena.send(handle: Long, grip: WindowGrip) {
            val root = defaultRootWindow.invokeWithArguments(display) as Long
            val x = allocate(JAVA_INT)
            val y = allocate(JAVA_INT)
            val unused = allocate(JAVA_LONG)
            queryPointer.invokeWithArguments(display, root, unused, unused, x, y, unused, unused, unused)

            val event = allocate(EVENT_SIZE, JAVA_LONG.byteAlignment())
            event.set(JAVA_INT, 0, CLIENT_MESSAGE)
            event.set(JAVA_LONG, 32, managedWindow(handle, root))
            event.set(JAVA_LONG, 40, atom("_NET_WM_MOVERESIZE"))
            event.set(JAVA_INT, 48, 32)
            val values = longArrayOf(x.get(JAVA_INT, 0).toLong(), y.get(JAVA_INT, 0).toLong(), grip.code, LEFT_BUTTON, FROM_PROGRAM)
            values.forEachIndexed { index, value -> event.set(JAVA_LONG, 56L + index * 8, value) }

            ungrabPointer.invokeWithArguments(display, 0L)
            sendEvent.invokeWithArguments(display, root, 0, SUBSTRUCTURE_NOTIFY or SUBSTRUCTURE_REDIRECT, event)
            flush.invokeWithArguments(display)
        }

        private fun Arena.atom(name: String) = internAtom.invokeWithArguments(display, allocateFrom(name), 0) as Long

        /** The one that the desktop knows: Java may draw in a window inside of it. */
        private fun Arena.managedWindow(handle: Long, root: Long): Long {
            val state = atom("WM_STATE")
            var window = handle
            while (window != 0L && window != root) {
                if (hasProperty(window, state)) return window
                val parent = allocate(JAVA_LONG)
                val unused = allocate(JAVA_LONG)
                val children = allocate(ADDRESS)
                if (queryTree.invokeWithArguments(display, window, unused, parent, children, unused) as Int == 0) break
                children.get(ADDRESS, 0).let { if (it != MemorySegment.NULL) free.invokeWithArguments(it) }
                window = parent.get(JAVA_LONG, 0)
            }
            return handle
        }

        private fun Arena.hasProperty(window: Long, property: Long): Boolean {
            val type = allocate(JAVA_LONG)
            val unused = allocate(JAVA_LONG)
            val value = allocate(ADDRESS)
            getProperty.invokeWithArguments(display, window, property, 0L, 0L, 0, 0L, type, unused, unused, unused, value)
            value.get(ADDRESS, 0).let { if (it != MemorySegment.NULL) free.invokeWithArguments(it) }
            return type.get(JAVA_LONG, 0) != 0L
        }
    }

    private const val EVENT_SIZE = 192L
    private const val CLIENT_MESSAGE = 33
    private const val LEFT_BUTTON = 1L
    private const val FROM_PROGRAM = 1L
    private const val SUBSTRUCTURE_NOTIFY = 1L shl 19
    private const val SUBSTRUCTURE_REDIRECT = 1L shl 20
}
