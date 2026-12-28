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
package org.eu.nl.syu.yareader.sync

import android.content.Context
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.library.BookHandle
import org.eu.nl.syu.yareader.library.SyncFolderRules
import org.eu.nl.syu.yareader.library.bookStorage
import org.eu.nl.syu.yareader.library.loadDocument
import org.eu.nl.syu.yareader.library.updateBookInfo
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor

/** What the files of the books say about them, before anybody has edited anything. */
internal object BookFiles {
    private val log = SRLog.create("bookfiles")
    private val known = HashMap<String, About>()

    /** @return null if that isn't known: the file can't be read, or it has been changed and says something about another book now. */
    suspend fun about(context: Context, book: BookInfo): About? {
        val fingerprint = book.fileInfo.fingerprint ?: return null
        known[fingerprint]?.let { return it }
        val address = book.fileInfo.address ?: return null
        val engine = ReaderEngineObjectsAccessor.leaseEngineObjects()
        return try {
            BackgroundThread.await { context.bookStorage.read(address) { read(it, address, fingerprint) } }?.also { known[fingerprint] = it }
        } catch (e: Exception) {
            log.error("cannot look into a book", e)
            null
        } finally {
            ReaderEngineObjectsAccessor.releaseEngineObject(engine)
        }
    }

    private fun read(book: BookHandle, address: BookAddress, fingerprint: String): About? {
        val view = ReaderEngines.active.createDocument().apply { createDocView() }
        try {
            if (!view.loadDocument(book, address, metadataOnly = true)) return null
            val info = BookInfo(address.toText())
            view.updateBookInfo(info, address, book.name, GenresCollection.getInstance())
            if (info.fileInfo.fingerprint != fingerprint) return null
            if (!SyncFolderRules.isExpectedFormat(info.fileInfo.fileName ?: book.name, info.format)) return null
            return BookFactsMapper.read(info, emptyMap()).about
        } finally {
            view.recycle()
        }
    }
}
