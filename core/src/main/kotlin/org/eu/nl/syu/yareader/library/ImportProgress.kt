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

package org.eu.nl.syu.yareader.library

import org.eu.nl.syu.yareader.core.TaskQueue
import org.eu.nl.syu.yareader.models.BookEncryption

/** Where an import has got to, and that there is only one at a time. For any thread. */
class ImportProgress : ImportListener {
    private val lock = Any()
    private val processed = LinkedHashMap<String, ItemStatus>()
    private val encrypted = LinkedHashMap<String, BookEncryption>()
    private var last = ImportStatus()
    private var isStopping = false
    private var processedCount = 0
    private var addedCount = 0

    private class Watcher(val observer: ImportObserver, val queue: TaskQueue)

    private var watcher: Watcher? = null

    /** The files that were finished since the observer was told the last time. */
    private var untold = ArrayList<Pair<String, ItemStatus>>()
    private var isTelling = false

    /** Called for each finished file on the thread of the import, with how many of how many there are. */
    @Volatile
    var onEachFinished: ((ItemStatus, count: Int, total: Int) -> Unit)? = null

    /** Called on the thread of the import when there is something new to see in the library, before the import has ended. */
    @Volatile
    var onNewBooks: (() -> Unit)? = null

    val status: ImportStatus
        get() = synchronized(lock) { last.copy(processedItems = LinkedHashMap(processed), encryptedItems = LinkedHashMap(encrypted)) }

    val isBusy: Boolean get() = synchronized(lock) { last.isBusy }
    val kind: ImportKind get() = synchronized(lock) { last.kind }

    /** There can be one. It is told everything on its [queue], about files many at once if they are finished faster than it listens. */
    fun observe(observer: ImportObserver, queue: TaskQueue) = synchronized(lock) {
        watcher = Watcher(observer, queue)
        untold = ArrayList()
        isTelling = false
    }

    fun stopObserving() = synchronized(lock) {
        watcher = null
        untold = ArrayList()
        if (!last.isBusy) forgetFiles()
    }

    /** Only who watches an import wants to know what has become of each file, and there may be thousands. */
    private fun forgetFiles() {
        processed.clear()
        encrypted.clear()
    }

    fun requestStop() = synchronized(lock) { isStopping = true }

    /** @return false if another import is running. */
    fun begin(kind: ImportKind): Boolean {
        synchronized(lock) {
            if (last.isBusy) return false
            last = ImportStatus(kind, isBusy = true)
            forgetFiles()
            isStopping = false
            processedCount = 0
            addedCount = 0
        }
        tell { onStarted() }
        return true
    }

    /** Tells the observer that its import has not begun. The one that is running goes on. */
    fun refuse() = tell { onError(ImportError.Busy) }

    fun end() {
        val end = synchronized(lock) {
            last = last.copy(isBusy = false, completed = true, percent = if (last.canceled) last.percent else 100)
            if (watcher == null) forgetFiles()
            last
        }
        tell {
            if (!end.canceled) onProgress(100, end.addedCount, end.skippedCount, end.totalFiles)
            onDone()
        }
    }

    override fun isStopRequested(): Boolean = synchronized(lock) { isStopping }

    override fun onFound(count: Int) {
        val now = synchronized(lock) { last.copy(totalFiles = count).also { last = it } }
        tell { onProgress(now.percent, now.addedCount, now.skippedCount, now.totalFiles) }
    }

    override fun onStarted(item: String) {
        synchronized(lock) { last = last.copy(currentItem = item) }
        tellOfFiles()
    }

    override fun onEncrypted(item: String, encryption: BookEncryption) = synchronized(lock) { encrypted[item] = encryption }

    override fun onFinished(item: String, status: ItemStatus) {
        val now = synchronized(lock) {
            processed[item] = status
            processedCount++
            if (status.isInLibrary) addedCount++
            val total = maxOf(last.totalFiles, processedCount)
            last = last.copy(percent = 100 * processedCount / total, addedCount = addedCount, skippedCount = processedCount - addedCount)
            if (watcher != null) untold.add(item to status)
            last
        }
        onEachFinished?.invoke(status, now.addedCount + now.skippedCount, now.totalFiles)
        tellOfFiles()
    }

    override fun onError(error: ImportError) {
        synchronized(lock) { last = last.copy(lastError = error, canceled = last.canceled || error == ImportError.Canceled) }
        tell { onError(error) }
    }

    override fun onLibraryChanged() {
        onNewBooks?.invoke()
    }

    /** A thousand files can be finished in less than a second. A message for each would keep a window from moving. */
    private fun tellOfFiles() {
        val to = synchronized(lock) {
            if (isTelling) return
            watcher?.also { isTelling = true } ?: return
        }
        to.queue.post {
            val (files, now) = synchronized(lock) {
                // Another one observes now
                if (watcher !== to) return@post
                isTelling = false
                (untold to last).also { untold = ArrayList() }
            }
            for ((item, status) in files) to.observer.onItemProcessed(item, status)
            if (now.isBusy) to.observer.onItemProcessing(now.currentItem)
            to.observer.onProgress(now.percent, now.addedCount, now.skippedCount, now.totalFiles)
        }
    }

    private fun tell(what: ImportObserver.() -> Unit) {
        val to = synchronized(lock) { watcher } ?: return
        to.queue.post { to.observer.what() }
    }
}
