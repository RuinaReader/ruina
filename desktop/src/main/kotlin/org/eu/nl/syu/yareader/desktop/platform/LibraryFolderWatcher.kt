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

package org.eu.nl.syu.yareader.desktop.platform

import java.io.File
import java.io.IOException
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_DELETE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.nio.file.StandardWatchEventKinds.OVERFLOW
import java.nio.file.WatchKey
import java.nio.file.WatchService
import java.nio.file.attribute.FileTime
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Which files in the library folder matter. */
interface WatchedFiles {
    /** Folders that count as empty: the app's own ones, for example. Never asked about the status folder. */
    fun isBookFolder(name: String, isTopLevel: Boolean): Boolean
    fun isBook(name: String): Boolean

    /** The name of the folder at the top in which each device writes what it knows. */
    val statusFolder: String
}

/**
 * Tells when something has changed in the folder with the books, at any depth. That only makes things faster: the truth
 * is what a scan of the folder finds.
 *
 * The system doesn't say when a file is complete, so a new or changed one counts only when its size and time have
 * stayed the same for [settleTime]. A scan can meet others that are still being written, see [isBeingWritten].
 *
 * If the system can't watch everything, for example because of its limit, it reports a change every [rescanInterval].
 * Changes that others make on a network drive are never seen.
 *
 * @param onChange is called on the watcher's own thread, and may be called many times for one change
 */
class LibraryFolderWatcher private constructor(
    private val root: File,
    private val files: WatchedFiles,
    private val settleTime: Duration,
    private val rescanInterval: Duration,
    private val maxFolders: Int,
    private val onChange: (Change) -> Unit
) : AutoCloseable {

    enum class Change { BOOKS, STATUS_FILES }

    private class Folder(val file: File, val isStatus: Boolean, val isTopLevel: Boolean)

    /** Null for a file that isn't there. */
    private data class State(val size: Long, val modified: FileTime)

    private class Waiting(val state: State?, val change: Change, val since: TimeSource.Monotonic.ValueTimeMark)

    private var service: WatchService? = null

    @Volatile
    private var isClosed = false

    // Only for the watcher's thread, once it runs
    private val keys = HashMap<File, WatchKey>()
    private val folders = HashMap<WatchKey, Folder>()
    private var nextRescan = TimeSource.Monotonic.markNow() + rescanInterval

    private val waiting = HashMap<File, Waiting>()

    /** False if some folders can't be watched, and are looked at from time to time instead. */
    @Volatile
    var isComplete = true
        private set

    /** Whether a scan should leave the file out for now. When it is complete, a change is reported. */
    fun isBeingWritten(file: File): Boolean = synchronized(waiting) { file in waiting }

    override fun close() {
        isClosed = true
        // This also ends the thread, if it is waiting for the system
        service?.close()
    }

    private fun start() {
        watchAll()
        thread(name = "library-watcher", isDaemon = true) {
            try {
                while (!isClosed) step()
            } catch (_: ClosedWatchServiceException) {
                // By close()
            }
        }
    }

    private fun step() {
        val service = service
        val pause = when {
            synchronized(waiting) { waiting.isNotEmpty() } -> settleTime / 4
            isComplete -> null
            else -> -nextRescan.elapsedNow()
        }?.inWholeMilliseconds?.coerceAtLeast(1)
        val first = when {
            service == null -> null.also { Thread.sleep(pause ?: rescanInterval.inWholeMilliseconds) }
            pause == null -> service.take()
            else -> service.poll(pause, TimeUnit.MILLISECONDS)
        }
        var hasLostEvents = false
        var key = first
        while (key != null) {
            if (!handle(key)) hasLostEvents = true
            key = service?.poll()
        }
        if (hasLostEvents || !isComplete && nextRescan.hasPassedNow()) {
            watchAll()
            Change.entries.forEach(::report)
        }
        reportSettled()
    }

    private fun report(change: Change) {
        if (!isClosed) onChange(change)
    }

    /** @return false if events were lost */
    private fun handle(key: WatchKey): Boolean {
        val events = key.pollEvents()
        val folder = folders[key] ?: return true
        var isWhole = true
        for (event in events) {
            if (event.kind() == OVERFLOW) isWhole = false
            else handle(folder, (event.context() as Path).toString(), event.kind() == ENTRY_CREATE)
        }
        if (!key.reset()) {
            forget(folder.file)
            // Unplugged or deleted. It may come back
            if (folder.file == root) {
                isComplete = false
                nextRescan = TimeSource.Monotonic.markNow()
            }
        }
        return isWhole
    }

    private fun handle(folder: Folder, name: String, isNew: Boolean) {
        val file = File(folder.file, name)
        val wasFolder = file in keys
        when {
            isNew && file.isDirectory -> when {
                folder.isStatus -> Unit
                isWatched(name, folder.isTopLevel) -> {
                    val isStatus = folder.isTopLevel && name == files.statusFolder
                    watch(file, isStatus, isTopLevel = false)
                    // It may have been moved here with everything in it
                    await(file, if (isStatus) Change.STATUS_FILES else Change.BOOKS)
                }
            }
            wasFolder && !file.exists() -> {
                val isStatus = folders[keys[file]]?.isStatus == true
                forget(file)
                await(file, if (isStatus) Change.STATUS_FILES else Change.BOOKS)
            }
            else -> changeOf(folder, name)?.let { await(file, it) }
        }
    }

    private fun isWatched(name: String, isTopLevel: Boolean) =
        if (name == files.statusFolder) isTopLevel else files.isBookFolder(name, isTopLevel)

    /** Null if it doesn't matter. Programs that copy use names with a dot until a file is complete. */
    private fun changeOf(folder: Folder, name: String): Change? = when {
        name.startsWith(".") -> null
        folder.isStatus -> Change.STATUS_FILES
        files.isBook(name) -> Change.BOOKS
        else -> null
    }

    private fun await(file: File, change: Change) = synchronized(waiting) {
        waiting[file] = Waiting(stateOf(file), change, TimeSource.Monotonic.markNow())
    }

    private fun stateOf(file: File): State? = try {
        State(file.length(), Files.getLastModifiedTime(file.toPath()))
    } catch (_: IOException) {
        null
    }

    private fun reportSettled() {
        val settled = synchronized(waiting) {
            waiting.replaceAll { file, old ->
                val state = stateOf(file)
                if (state == old.state) old else Waiting(state, old.change, TimeSource.Monotonic.markNow())
            }
            val ready = waiting.filterValues { it.since.elapsedNow() >= settleTime }
            waiting.keys.removeAll(ready.keys)
            ready.values.mapTo(sortedSetOf()) { it.change }
        }
        settled.forEach(::report)
    }

    /** Also after lost events: folders that are watched already stay so. */
    private fun watchAll() {
        nextRescan = TimeSource.Monotonic.markNow() + rescanInterval
        isComplete = true
        if (service == null) {
            service = try {
                FileSystems.getDefault().newWatchService()
            } catch (_: IOException) {
                null // Another limit of the system
            }
            if (isClosed) service?.close()
        }
        keys.keys.filterNot { it.isDirectory }.forEach(::forget)
        watch(root, isStatus = false, isTopLevel = true)
    }

    private fun watch(file: File, isStatus: Boolean, isTopLevel: Boolean) {
        val folder = Folder(file, isStatus, isTopLevel)
        when (register(folder)) {
            Registration.DONE -> Unit
            // The rest of the tree would fail as well, or never end
            Registration.FAILED -> {
                isComplete = false
                return
            }
            Registration.KNOWN_ELSEWHERE -> return
        }
        // Only now: what is created after this gives an event
        file.listFiles()?.forEach { child ->
            when {
                child.isDirectory -> if (!isStatus && isWatched(child.name, isTopLevel))
                    watch(child, isTopLevel && child.name == files.statusFolder, isTopLevel = false)
                isRecent(child) -> changeOf(folder, child.name)?.let { await(child, it) }
            }
        }
    }

    private enum class Registration { DONE, FAILED, KNOWN_ELSEWHERE }

    private fun register(folder: Folder): Registration {
        val service = service ?: return Registration.FAILED
        if (folder.file !in keys && keys.size >= maxFolders) return Registration.FAILED
        while (true) {
            val key = try {
                folder.file.toPath().register(service, ENTRY_CREATE, ENTRY_MODIFY, ENTRY_DELETE)
            } catch (_: IOException) {
                // The limit of the system. One that has just been deleted doesn't count
                return if (folder.file.isDirectory || folder.file == root) Registration.FAILED else Registration.KNOWN_ELSEWHERE
            }
            // The system knows folders by what they are, not by name
            val known = folders[key]
            if (known == null || known.file == folder.file) {
                keys[folder.file] = key
                folders[key] = folder
                return Registration.DONE
            }
            // Two ways to the same folder, by a link. It is enough to watch one
            if (known.file.exists()) return Registration.KNOWN_ELSEWHERE
            // It was moved here, and the event for the old place comes later
            forget(known.file)
        }
    }

    /** With everything below it. After a move, the system would go on watching it at the new place. */
    private fun forget(folder: File) {
        keys.keys.filter { it.startsWith(folder) }.forEach { file ->
            keys.remove(file)?.let {
                it.cancel()
                folders.remove(it)
            }
        }
    }

    /** By the time that nobody can set: a copy often has the time of its original. */
    private fun isRecent(file: File): Boolean = try {
        val changed = Files.getAttribute(file.toPath(), "unix:ctime") as FileTime
        System.currentTimeMillis() - changed.toMillis() < settleTime.inWholeMilliseconds
    } catch (_: IOException) {
        false
    }

    companion object {
        private const val MAX_FOLDERS = 20_000

        /**
         * Begins to watch. Scan the folder after this has returned, then nothing is missed. It goes through all
         * folders: not for the thread of the window.
         */
        fun start(
            root: File,
            files: WatchedFiles,
            settleTime: Duration = 2.seconds,
            rescanInterval: Duration = 5.minutes,
            maxFolders: Int = MAX_FOLDERS,
            onChange: (Change) -> Unit
        ): LibraryFolderWatcher =
            LibraryFolderWatcher(root.absoluteFile, files, settleTime, rescanInterval, maxFolders, onChange).also { it.start() }
    }
}
