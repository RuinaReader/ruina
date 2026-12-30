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
import java.awt.Container
import java.awt.Frame
import java.awt.Point
import java.awt.Window
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.accessibility.Accessible
import javax.accessibility.AccessibleContext
import javax.swing.SwingUtilities
import kotlin.concurrent.thread
import org.eu.nl.syu.yareader.ui.platform.DesktopPickers

/**
 * Not a test: starts the program and does in its window what is written to it, one command for each line. For a look at
 * the screens by hand, also in a session without a screen (`kwin_wayland --virtual --xwayland`). Run it with the class
 * path of the tests, and with HOME somewhere else than your own library.
 *
 * tap <text or x,y> · twice · hold · right · drag <x,y> <x,y> · type <text> · key <name, as in CTRL+F> · scroll <lines> [x,y] · list · size <w>x<h> · maximize ·
 * answer <paths, with : between them>, for all file dialogs from now on · close
 */
fun main(arguments: Array<String>) {
    thread(isDaemon = true, name = "look") { for (line in generateSequence(::readLine)) println(LookCommand(line).run()) }
    org.eu.nl.syu.yareader.desktop.main(arguments)
}

private class LookCommand(line: String) {
    private val name = line.substringBefore(' ')
    private val value = line.substringAfter(' ', "")

    fun run(): String = try {
        val window = Window.getWindows().lastOrNull { it.isShowing } ?: return "no window"
        when (name) {
            "tap" -> press(window, MouseEvent.BUTTON1)
            "right" -> press(window, MouseEvent.BUTTON3)
            "twice" -> press(window, MouseEvent.BUTTON1).also { Thread.sleep(60) }.also { press(window, MouseEvent.BUTTON1) }
            "drag" -> drag(window)
            "hold" -> press(window, MouseEvent.BUTTON1, 800)
            "type" -> value.forEach { send(window) { c -> KeyEvent(c, KeyEvent.KEY_TYPED, now(), 0, KeyEvent.VK_UNDEFINED, it) } }.let { "typed" }
            "key" -> key(window)
            "scroll" -> scroll(window)
            "list" -> onWindow { found(window).joinToString("\n") { (text, at) -> "${at.x},${at.y}\t$text" } }
            "size" -> onWindow { value.split('x').map(String::toInt).let { (w, h) -> window.setSize(w, h) } }.let { "resized" }
            "maximize" -> onWindow { (window as Frame).extendedState = Frame.MAXIMIZED_BOTH }.let { "maximized" }
            "answer" -> {
                DesktopPickers.current = object : DesktopPickers {
                    override suspend fun pick(what: DesktopPickers.Choice) = value.split(':').filter { it.isNotEmpty() }
                    override suspend fun save(name: String) = value.ifEmpty { null }
                }
                "will answer"
            }
            "close" -> onWindow { window.dispatchEvent(java.awt.event.WindowEvent(window, java.awt.event.WindowEvent.WINDOW_CLOSING)) }.let { "closed" }
            else -> "unknown: $name"
        }
    } catch (e: Exception) {
        "failed: $e"
    }

    private fun now() = System.currentTimeMillis()

    private fun <T> onWindow(action: () -> T): T {
        val result = CompletableFuture<T>()
        SwingUtilities.invokeLater { runCatching(action).fold(result::complete, result::completeExceptionally) }
        // What opens a dialog of Java only returns when that is closed
        return result.get(2, TimeUnit.SECONDS)
    }

    /** What a screen reader would read, and where its middle is in the window. */
    private fun found(window: Window): List<Pair<String, Point>> {
        val origin = window.locationOnScreen
        val result = ArrayList<Pair<String, Point>>()
        fun walk(context: AccessibleContext) {
            val text = listOfNotNull(context.accessibleName, context.accessibleDescription).filter { it.isNotBlank() }.distinct().joinToString(" / ")
            val component = context.accessibleComponent
            if (text.isNotEmpty() && component != null && component.isShowing) {
                val size = component.size
                val at = component.locationOnScreen
                if (at != null && size != null && size.width > 0) result += text to Point(at.x - origin.x + size.width / 2, at.y - origin.y + size.height / 2)
            }
            for (i in 0 until context.accessibleChildrenCount) context.getAccessibleChild(i)?.accessibleContext?.let(::walk)
        }
        (window as Accessible).accessibleContext?.let(::walk)
        return result.distinct()
    }

    private fun place(window: Window): Point {
        Regex("""(\d+),(\d+)""").matchEntire(value)?.destructured?.let { (x, y) -> return Point(x.toInt(), y.toInt()) }
        val all = onWindow { found(window) }
        return (all.firstOrNull { it.first == value } ?: all.firstOrNull { value in it.first })?.second ?: throw NoSuchElementException("'$value'")
    }

    private fun target(window: Window, at: Point): Component = SwingUtilities.getDeepestComponentAt(window, at.x, at.y) ?: window

    private fun press(window: Window, button: Int, millis: Long = 40): String {
        val at = place(window)
        val mask = InputEvent.getMaskForButton(button)
        fun mouse(kind: Int, modifiers: Int, clicks: Int) = onWindow {
            val component = target(window, at)
            val local = SwingUtilities.convertPoint(window, at, component)
            component.dispatchEvent(MouseEvent(component, kind, now(), modifiers, local.x, local.y, clicks, button == MouseEvent.BUTTON3, if (clicks == 0) 0 else button))
        }
        mouse(MouseEvent.MOUSE_MOVED, 0, 0)
        mouse(MouseEvent.MOUSE_PRESSED, mask, 1)
        Thread.sleep(millis)
        mouse(MouseEvent.MOUSE_RELEASED, 0, 1)
        return "${at.x},${at.y}"
    }

    private fun drag(window: Window): String {
        val (from, to) = value.split(' ').map { it.split(',').map(String::toInt).let { (x, y) -> Point(x, y) } }
        val component = target(window, from)
        fun mouse(kind: Int, at: Point, modifiers: Int = InputEvent.BUTTON1_DOWN_MASK) = onWindow {
            val local = SwingUtilities.convertPoint(window, at, component)
            component.dispatchEvent(MouseEvent(component, kind, now(), modifiers, local.x, local.y, 1, false, if (kind == MouseEvent.MOUSE_DRAGGED) 0 else MouseEvent.BUTTON1))
        }
        mouse(MouseEvent.MOUSE_PRESSED, from)
        for (step in 1..DRAG_STEPS) {
            mouse(MouseEvent.MOUSE_DRAGGED, Point(from.x + (to.x - from.x) * step / DRAG_STEPS, from.y + (to.y - from.y) * step / DRAG_STEPS))
            Thread.sleep(20)
        }
        mouse(MouseEvent.MOUSE_RELEASED, to, 0)
        return "dragged"
    }

    private fun send(window: Window, event: (Component) -> KeyEvent) = onWindow {
        val component = window.mostRecentFocusOwner ?: firstLeaf(window)
        component.dispatchEvent(event(component))
    }

    private fun firstLeaf(container: Container): Component = container.components.firstOrNull()?.let { if (it is Container) firstLeaf(it) else it } ?: container

    private fun key(window: Window): String {
        val parts = value.uppercase().split('+')
        val code = KeyEvent::class.java.getField("VK_${parts.last()}").getInt(null)
        val modifiers = parts.dropLast(1).fold(0) { all, it ->
            all or when (it) {
                "CTRL" -> InputEvent.CTRL_DOWN_MASK
                "SHIFT" -> InputEvent.SHIFT_DOWN_MASK
                else -> InputEvent.ALT_DOWN_MASK
            }
        }
        for (kind in listOf(KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED)) {
            send(window) { KeyEvent(it, kind, now(), modifiers, code, KeyEvent.CHAR_UNDEFINED) }
        }
        return value
    }

    private fun scroll(window: Window): String {
        val (lines, place) = value.split(' ').let { it[0].toInt() to it.getOrNull(1) }
        val at = place?.split(',')?.map(String::toInt)?.let { (x, y) -> Point(x, y) } ?: Point(window.width / 2, window.height / 2)
        onWindow {
            val component = target(window, at)
            val local = SwingUtilities.convertPoint(window, at, component)
            component.dispatchEvent(
                MouseWheelEvent(component, MouseEvent.MOUSE_WHEEL, now(), 0, local.x, local.y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, lines)
            )
        }
        return "scrolled"
    }

    private companion object {
        const val DRAG_STEPS = 10
    }
}
