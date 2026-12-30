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

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.ui.platform.isForMenu

/** What somebody does with the mouse on a page. */
interface PageMouse {
    /** Any button is down. */
    fun onPress()

    /**
     * Before it is known whether a second click follows.
     *
     * @return true if everything is done, and whatever follows is a click of its own
     */
    fun onClick(at: Offset): Boolean
    fun onDoubleClick(at: Offset)

    /** The button is held down without moving the mouse. */
    fun onHold(at: Offset)

    /** @param isDone the button is up again */
    fun onDrag(from: Offset, to: Offset, isDone: Boolean)
    /** @param lines below 0 to go up. Parts of lines come from touch pads */
    fun onWheel(lines: Float)
}

/** Reads the mouse until it is cancelled. */
suspend fun PointerInputScope.follow(mouse: PageMouse) = coroutineScope {
    var hold: Job? = null
    var lastClick: Pair<Long, Offset>? = null
    val slop = SLOP.toPx()
    awaitPointerEventScope {
        var from: Offset? = null
        var isDragged = false
        var isSecond = false
        var isHeld = false
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.first()
            val at = change.position
            when (event.type) {
                PointerEventType.Press -> if (event.buttons.isForMenu) {
                    // The menu opens, which is not for the page to do
                    from = null
                    hold?.cancel()
                    lastClick = null
                } else if (event.buttons.isPrimaryPressed) {
                    mouse.onPress()
                    from = at
                    isDragged = false
                    isHeld = false
                    hold?.cancel()
                    hold = launch {
                        delay(HOLD_MILLIS)
                        isHeld = true
                        mouse.onHold(at)
                    }
                    isSecond = lastClick?.let { (time, place) -> change.uptimeMillis - time < DOUBLE_CLICK_MILLIS && (at - place).getDistance() <= slop * 2 } == true
                }
                PointerEventType.Move -> {
                    val start = from
                    if (start != null && (isDragged || (at - start).getDistance() > slop)) {
                        isDragged = true
                        hold?.cancel()
                        mouse.onDrag(start, at, isDone = false)
                    }
                }
                PointerEventType.Release -> {
                    val start = from
                    from = null
                    hold?.cancel()
                    if (start != null && isDragged) mouse.onDrag(start, at, isDone = true)
                    else if (start != null && !isHeld) {
                        if (isSecond) {
                            lastClick = null
                            mouse.onDoubleClick(at)
                        } else lastClick = if (mouse.onClick(at)) null else change.uptimeMillis to at
                    }
                }
                PointerEventType.Scroll -> mouse.onWheel(change.scrollDelta.y.takeIf { it != 0f } ?: change.scrollDelta.x)
            }
            for (it in event.changes) it.consume()
        }
    }
}

private val SLOP = 4.dp
private const val DOUBLE_CLICK_MILLIS = 230L
private const val HOLD_MILLIS = 450L

/** Makes whole pages of what a wheel or a touch pad says. */
class WheelPages(private val now: () -> Long = System::currentTimeMillis) {
    private var sum = 0f
    private var last = 0L

    /** @return 1 or -1 if a page is to be turned, else 0 */
    fun add(lines: Float): Int {
        val time = now()
        if (time - last > REST_MILLIS || sum * lines < 0) sum = 0f
        last = time
        sum += lines
        if (abs(sum) < 1f) return 0
        val direction = if (sum > 0) 1 else -1
        sum = 0f
        return direction
    }

    private companion object {
        const val REST_MILLIS = 400L
    }
}

/** What the keys do while a page is in front. Those that work in all of the window are in [MainWindow]. */
enum class PageKey {
    NEXT_PAGE, PREVIOUS_PAGE, DOWN, UP, START, END, NEXT_CHAPTER, PREVIOUS_CHAPTER, MENU, SEARCH, COPY, LARGER, SMALLER, USUAL_SIZE;

    companion object {
        fun of(event: KeyEvent): PageKey? {
            if (event.type != KeyEventType.KeyDown || event.isAltPressed || event.isMetaPressed) return null
            return if (event.isCtrlPressed) when (event.key) {
                Key.F -> SEARCH
                Key.C, Key.Insert -> COPY
                Key.Plus, Key.Equals, Key.NumPadAdd -> LARGER
                Key.Minus, Key.NumPadSubtract -> SMALLER
                Key.Zero, Key.NumPad0 -> USUAL_SIZE
                Key.PageDown -> NEXT_CHAPTER
                Key.PageUp -> PREVIOUS_CHAPTER
                else -> null
            } else when (event.key) {
                Key.DirectionRight, Key.PageDown -> NEXT_PAGE
                Key.DirectionLeft, Key.PageUp -> PREVIOUS_PAGE
                Key.Spacebar -> if (event.isShiftPressed) PREVIOUS_PAGE else NEXT_PAGE
                Key.DirectionDown -> DOWN
                Key.DirectionUp -> UP
                Key.MoveHome -> START
                Key.MoveEnd -> END
                Key.Enter, Key.NumPadEnter, Key.M, Key.Menu, Key.F10 -> MENU
                else -> null
            }
        }
    }
}
