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
 * One end stays where it is, at a place in the book and not on the screen, while the other one follows the finger.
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

    /**
     * What is to be drawn over the page. Everything is in its coordinates.
     *
     * @property lines left, top, right and bottom of each line
     * @property start the lower corner where the text begins, for a handle. Null if that isn't on the page
     * @property end the one where it ends
     */
    class Marked(val lines: IntArray, val start: PagePoint?, val end: PagePoint?) {
        inline fun forEachLine(draw: (left: Int, top: Int, right: Int, bottom: Int) -> Unit) {
            for (i in lines.indices step 4) draw(lines[i], lines[i + 1], lines[i + 2], lines[i + 3])
        }
    }

    var listener: Listener? = null

    /** Not null from the moment when the user wants to select something. */
    @Volatile
    var current: Selection? = null
        private set

    /** Null if nothing is selected. Whoever draws the page draws this too, see [ReaderSession.selectionTint]. */
    @Volatile
    var marked: Marked? = null
        private set

    /** The next touch of the page selects text. */
    @Volatile
    var isBeginning = false

    /** When the user draws an end of the selection to the edge of the page, the book scrolls, so that it can go on there. */
    var isScrolling = true

    val isThere: Boolean get() = current?.isNotEmpty == true

    /** What stays selected: its two ends, which can be the same. On the thread of the engine. */
    private var anchor: Pair<String, String>? = null

    /** Where the mouse was pressed for what is being selected. */
    private var draggedFrom: Pair<Int, Int>? = null

    private var lastUpdate = 0L

    /** Lets the user select text with the next touch. */
    fun begin() {
        // In turn with the end of the selection before
        session.onEngine({}) {
            current = Selection()
            draggedFrom = null
            isBeginning = true
        }
    }

    /** Selects what is between two places, as with the button of a mouse. The first one can be below the other, and has to be the same until the user lets go. */
    fun drag(fromX: Int, fromY: Int, toX: Int, toY: Int, isWholeWords: Boolean, isFinal: Boolean) {
        isBeginning = false
        if (current == null || draggedFrom != fromX to fromY) {
            draggedFrom = fromX to fromY
            // Only the place: it is between two words as often as in one
            stayAt(fromX, fromY, isWholeWords = false)
        }
        extendTo(toX, toY, isWholeWords, isFinal)
    }

    /** Selects the word at a place. Afterwards, [extendTo] can go on from it. */
    fun selectWord(x: Int, y: Int, isFinal: Boolean = true) {
        draggedFrom = null
        stayAt(x, y, isWholeWords = true)
        extendTo(x, y, isWholeWords = true, isFinal)
    }

    private fun stayAt(x: Int, y: Int, isWholeWords: Boolean) {
        if (current == null) current = Selection()
        session.onEngine({
            if (session.document.clearSelection()) {
                // What was found here is not marked any more
                session.images.invalidate()
                session.draw()
            }
            val there = Selection()
            anchor = if (session.document.selectText(x, y, x, y, isWholeWords, there)) endsOf(there) else null
        })
    }

    /** The user has got hold of one end of the selection: the other one stays. */
    fun hold(isStart: Boolean) = session.onEngine({
        anchor = current?.let(::endsOf)?.let { (start, end) -> if (isStart) end to end else start to start }
    })

    private fun endsOf(selection: Selection): Pair<String, String>? = (selection.startXPtr ?: return null) to (selection.endXPtr ?: return null)

    /** Selects what is between a place on the page and what stays. */
    fun extendTo(x: Int, y: Int, isWholeWords: Boolean, isFinal: Boolean) {
        val id = ++lastUpdate
        val before = current?.takeIf { it.isNotEmpty }
        session.onEngine({
            // While the finger moves, only the last place counts
            if (id != lastUpdate && !isFinal) return@onEngine
            val (from, to) = anchor ?: return@onEngine
            val now = Selection()
            if (session.document.extendSelection(from, to, x, y, isWholeWords, now)) {
                mark(now)
                current = now
                session.showSelection()
            }
        }) {
            val selected = current?.takeIf { it.isNotEmpty }
            listener?.onChanged(selected, hasNewText = selected != null && selected.text != before?.text.orEmpty(), isFinal)
            // Not for a word that is only chosen there: the page would jump, and back again afterwards
            if (selected != null && isScrolling && !isFinal && before != null) {
                val height = session.images.height
                val edge = height / EDGE_PART
                // The rest of the text may be on the next page
                val isAtTop = selected.startHandleWndPos.y < edge && selected.startHandleDocPos.y < before.startHandleDocPos.y
                val isAtBottom = selected.endHandleWndPos.y > height - edge && selected.endHandleDocPos.y > before.endHandleDocPos.y
                if (isAtTop || isAtBottom) session.setScrolled(true)
            }
            if (isFinal && selected?.text.isNullOrEmpty()) clear()
        }
    }

    /** The user has let go, and nothing else has changed. */
    fun finish() = session.onEngine({}) {
        val selected = current?.takeIf { it.isNotEmpty }
        listener?.onChanged(selected, hasNewText = false, isFinal = true)
        if (selected?.text.isNullOrEmpty()) clear()
    }

    fun clear() {
        listener?.onCleared()
        if (!session.isOpen) return
        draggedFrom = null
        session.onEngine({
            if (!session.isOpen) return@onEngine
            if (session.document.clearSelection()) session.images.invalidate()
            anchor = null
            current = null
            marked = null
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
        current?.takeIf { it.isNotEmpty }?.let(::mark)
    }

    /** Finds out where the [selection] is now. */
    private fun mark(selection: Selection) {
        val lines = session.document.getSelectionPlaces()
        fun isShown(place: PagePoint) = session.document.docToWindowPoint(place.x, place.y)?.takeIf { it.y in 0..session.images.height }
        val start = isShown(selection.startHandleDocPos)?.let { if (lines.isEmpty()) it else PagePoint(lines[0], lines[3]) }
        val end = isShown(selection.endHandleDocPos)?.let { if (lines.isEmpty()) it else PagePoint(lines[lines.size - 2], lines[lines.size - 1]) }
        start?.let { selection.startHandleWndPos = it }
        end?.let { selection.endHandleWndPos = it }
        marked = Marked(lines, start, end)
    }

    private companion object {
        const val EDGE_PART = 7
    }
}
