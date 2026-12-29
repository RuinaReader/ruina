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

package org.eu.nl.syu.yareader.tts

import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.reader.ReaderCommand
import org.eu.nl.syu.yareader.reader.ReaderSession
import org.eu.nl.syu.yareader.reader.Selection

/**
 * The sentences of the open book, from the page or the selected text on. The one that is read is marked, and the page
 * follows it. The book has to be scrolled for that, see [ReaderSession.setScrolled]. For the main thread.
 */
class BookSentences(private val session: ReaderSession) : SentenceSource {
    private var marked: Selection? = null

    /** Where the marked sentence begins */
    val place: String? get() = marked?.startXPtr

    override suspend fun current(): String? = marked?.text ?: mark(ReaderCommand.DCMD_SELECT_FIRST_SENTENCE)

    override suspend fun next(): String? = mark(ReaderCommand.DCMD_SELECT_NEXT_SENTENCE)

    override suspend fun previous(): String? = mark(ReaderCommand.DCMD_SELECT_PREV_SENTENCE)

    private suspend fun mark(command: ReaderCommand): String? {
        val (sentence, top) = BackgroundThread.await {
            if (!session.isOpen || !session.document.processCommand(command, ReaderCommand.DCMD_SELECT_FLAG_DONT_CHANGE_POS)) return@await null
            session.document.getSelection()?.let { it to session.document.getPositionProps(null)?.y }
        } ?: return null
        marked = sentence
        // A page that moves with each sentence is hard to follow
        val isInUpperPart = top != null && session.topFor(sentence) - top in 0 until session.images.height / 4
        if (!isInUpperPart) session.goTo(sentence)
        // Also if the page can't move any further
        session.redraw()
        return sentence.text.orEmpty()
    }
}
