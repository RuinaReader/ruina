/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

import android.os.FileObserver
import org.eu.nl.syu.yareader.core.SRLog
import java.io.File

/**
 * Tells at once when something changes in the folder with the books, at any depth.
 *
 * Android watches single folders only, so there is an observer for each of them.
 *
 * @param onBooksChanged may be called from any thread, and many times for one change.
 * @param onStatusChanged another device has written what it knows.
 */
class SyncFolderWatcher(
    private val root: File,
    private val onBooksChanged: () -> Unit,
    private val onStatusChanged: () -> Unit
) {
    // An observer that nobody holds on to stops working
    private val observers = HashMap<String, FileObserver>()
    private var isStopped = false

    /** Goes through all folders: not for the main thread. */
    fun start() {
        watch(root, isTopLevel = true)
        log.info("watching ${synchronized(observers) { observers.size }} folders")
    }

    fun stop() {
        synchronized(observers) {
            isStopped = true
            observers.values.forEach { it.stopWatching() }
            observers.clear()
        }
    }

    private fun watch(folder: File, isTopLevel: Boolean) {
        val isStatus = folder.name == SyncFolder.STATUS
        synchronized(observers) {
            if (isStopped || observers.size >= MAX_FOLDERS) return
            observers.remove(folder.path)?.stopWatching()
            observers[folder.path] = observe(folder, isStatus, isTopLevel).also { it.startWatching() }
        }
        if (isStatus) return
        folder.listFiles { file -> file.isDirectory }?.forEach { child ->
            if (isWatched(child.name, isTopLevel)) watch(child, isTopLevel = false)
        }
    }

    private fun isWatched(name: String, isTopLevel: Boolean) =
        name == SyncFolder.STATUS || SyncFolderRules.shouldScanFolder(name, isTopLevel)

    @Suppress("DEPRECATION") // The other constructor needs Android 10
    private fun observe(folder: File, isStatus: Boolean, isTopLevel: Boolean) = object : FileObserver(folder.path, EVENTS) {
        override fun onEvent(event: Int, name: String?) {
            if (name == null) return
            val file = File(folder, name)
            when {
                isStatus -> if (!name.startsWith(".")) onStatusChanged()
                event and (CREATE or MOVED_TO) != 0 && file.isDirectory -> if (isWatched(name, isTopLevel)) {
                    // It may already have something in it
                    watch(file, isTopLevel = false)
                    if (name == SyncFolder.STATUS) onStatusChanged() else onBooksChanged()
                }
                // A new file is complete when it is closed, and a synced one when it gets its final name
                event and CREATE != 0 -> Unit
                SyncFolderRules.isBook(name) || event and (DELETE or MOVED_FROM) != 0 -> if (!name.startsWith(".")) onBooksChanged()
            }
        }
    }

    private companion object {
        private val log = SRLog.create("syncwatch")
        private const val EVENTS = FileObserver.CREATE or FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO or
            FileObserver.MOVED_FROM or FileObserver.DELETE
        private const val MAX_FOLDERS = 2000
    }
}
