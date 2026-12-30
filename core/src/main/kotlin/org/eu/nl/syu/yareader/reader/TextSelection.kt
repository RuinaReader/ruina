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

package org.eu.nl.syu.yareader.reader

import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.engine.PagePoint

/**
 * The text of a page that the user has selected. All of it is for the main thread, unless something else is said.
 *
 * Get it from [ReaderSession.selection].
 */
class TextSelection internal constructor(private val session: ReaderSession) {
    interface Listener {
        /**
         * @param hasNewText other text is selected than before
         * @param isFinal the user has let go. Null or empty text was not worth it, and [onCleared] follows
         */
        fun onChanged(selection: Selection?, hasNewText: Boolean, isFinal: Boolean)
        fun onCleared()
    }

    var listener: Listener? = null

    /** Not null from the moment when the user wants to select something. */
    @Volatile
    var current: Selection? = null
        private set

    /** The next touch of the page selects text. */
    @Volatile
    var isBeginning = false

    /** When the user draws an end of the selection to the edge of the page, the book scrolls, so that it can go on there. */
    var isScrolling = true

    val isThere: Boolean get() = current?.isNotEmpty == true

    /** Where the finger or the mouse was, in the coordinates of the page. */
    val from = PagePoint()
    val to = PagePoint()

    private var lastUpdate = 0L

    /** Lets the user select text with the next touch. */
    fun begin() {
        // In turn with the end of the selection before
        session.onEngine({}) {
            current = Selection()
            isBeginning = true
        }
    }

    /** Selects what is between two places at once, as with the button of a mouse. The first one can be below the other. */
    fun drag(fromX: Int, fromY: Int, toX: Int, toY: Int, isWholeWords: Boolean, isFinal: Boolean) {
        if (current == null) current = Selection()
        isBeginning = false
        from.set(fromX, fromY)
        to.set(toX, toY)
        update(isWholeWords, isFinal)
    }

    /** Selects the word at a place. */
    fun selectWord(x: Int, y: Int) {
        current = Selection()
        drag(x, y, x, y, isWholeWords = true, isFinal = true)
    }

    /** Selects what is between [from] and [to]. */
    fun update(isWholeWords: Boolean, isFinal: Boolean) {
        val id = ++lastUpdate
        val textBefore = current?.text.orEmpty()
        val placesBefore = current?.takeIf { it.isNotEmpty }?.run { startHandleDocPos.copy() to endHandleDocPos.copy() }
        val (startX, startY) = from
        val (endX, endY) = to
        session.onEngine({
            // While the finger moves, only the last place counts
            if (id != lastUpdate && !isFinal) return@onEngine
            if (session.document.selectText(startX, startY, endX, endY, isWholeWords, current)) {
                session.images.invalidate()
                session.draw()
            }
        }) {
            val selected = current?.takeIf { it.isNotEmpty }
            if (selected != null) {
                from.x = selected.startHandleWndPos.x
                to.x = selected.endHandleWndPos.x
                to.y = selected.endHandleWndPos.y - HANDLE_GAP
            }
            listener?.onChanged(selected, hasNewText = selected != null && selected.text != textBefore, isFinal)
            // Not for a word that is only chosen there: the page would jump, and back again afterwards
            if (selected != null && isScrolling && !isFinal && placesBefore != null) {
                val height = session.images.height
                val edge = height / EDGE_PART
                // The rest of the text may be on the next page
                val isAtTop = selected.startHandleWndPos.y < edge && selected.startHandleDocPos.y < placesBefore.first.y
                val isAtBottom = selected.endHandleWndPos.y > height - edge && selected.endHandleDocPos.y > placesBefore.second.y
                if (isAtTop || isAtBottom) session.setScrolled(true)
            }
            if (isFinal && selected?.text.isNullOrEmpty()) clear()
        }
    }

    fun clear() {
        listener?.onCleared()
        if (!session.isOpen) return
        session.onEngine({
            if (!session.isOpen) return@onEngine
            session.document.clearSelection()
            session.images.invalidate()
            current = null
            session.draw()
        }) {
            isBeginning = false
            listener?.onCleared()
            session.setScrolled(false)
        }
    }

    /** The page may have moved below the selection. On the thread of the engine. */
    internal fun followPage() {
        BackgroundThread.ensureBackground()
        val selected = current?.takeIf { it.isNotEmpty } ?: return
        val before = selected.startHandleWndPos
        val (startX, startY) = selected.startHandleDocPos
        val (endX, endY) = selected.endHandleDocPos
        session.document.docToWindowPoint(startX, startY)?.let { selected.startHandleWndPos = it }
        session.document.docToWindowPoint(endX, endY)?.let { selected.endHandleWndPos = it }
        val dx = selected.startHandleWndPos.x - before.x
        val dy = selected.startHandleWndPos.y - before.y
        for (point in listOf(from, to)) point.set(point.x + dx, point.y + dy)
    }

    private fun PagePoint.set(x: Int, y: Int) {
        this.x = x
        this.y = y
    }

    private companion object {
        // Above the handle, where the text is
        const val HANDLE_GAP = 3
        const val EDGE_PART = 7
    }
}
