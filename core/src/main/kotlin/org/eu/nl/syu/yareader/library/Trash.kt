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

package org.eu.nl.syu.yareader.library

import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.SyncJson

/**
 * Deleted books are kept in a folder beside the others for a while.
 *
 * Only what is in the list here is ever deleted by itself. In the folder there may be files from before there was a list,
 * and nobody was told that those would go.
 *
 * @param file for the list. It must not get into a backup: it is about the files of this device.
 */
class Trash(private val file: File, private val settings: KeyValueStore) {
    /**
     * @property name in the folder of the deleted books.
     * @property path where it was, below the folder for books.
     */
    @Serializable
    data class Entry(val name: String, val path: String, val title: String? = null, val at: Long = 0L, val size: Long = 0L)

    private val _entries = MutableStateFlow<List<Entry>?>(null)

    /** The last deleted first; null as long as it isn't loaded. */
    val entries: StateFlow<List<Entry>?> = _entries.asStateFlow()

    @Synchronized
    fun load(): List<Entry> = _entries.value ?: read().also { _entries.value = it }

    /** How many days books are kept; 0 without an end. */
    val days: Int get() = settings.getString(PropNames.App.TRASH_DAYS)?.toIntOrNull()?.coerceAtLeast(0) ?: DEFAULT_DAYS

    @Synchronized
    internal fun add(name: String, path: String, title: String?, size: Long) =
        save(listOf(Entry(name, path, title, System.currentTimeMillis(), size)) + load().filter { it.name != name })

    /**
     * Puts a book back to where it was. It still has to be added to the library.
     *
     * @return false if it isn't there any more, or can't be moved.
     */
    @Synchronized
    fun restore(entry: Entry, storage: BookStorage): Boolean {
        val isBack = storage.bringBack(entry.name, entry.path)
        if (isBack || storage.findDeleted(entry.name) == FileState.NOT_THERE) forget(listOf(entry))
        return isBack
    }

    /** Deletes these for good. */
    @Synchronized
    fun delete(entries: Collection<Entry>, storage: BookStorage) {
        val gone = entries.filter { storage.deleteForGood(it.name) || storage.findDeleted(it.name) == FileState.NOT_THERE }
        forget(gone)
        log.info("${gone.size} of ${entries.size} deleted books are gone for good")
    }

    /** Deletes what has been here for longer than the user wants. */
    fun clean(storage: BookStorage) {
        val days = days
        if (days == 0) return
        val now = System.currentTimeMillis()
        // A clock that was wrong for a moment must not cost anybody a book
        val old = load().filter { it.at in 1..now - days * DAY_MS }
        if (old.isNotEmpty()) delete(old, storage)
    }

    private fun forget(entries: Collection<Entry>) = save(load() - entries.toSet())

    private fun read(): List<Entry> = try {
        if (file.exists()) SyncJson.decodeFromString(LIST, file.readText()) else emptyList()
    } catch (e: Exception) {
        log.error("cannot read which books were deleted", e)
        emptyList()
    }

    private fun save(entries: List<Entry>) {
        _entries.value = entries
        try {
            file.parentFile?.mkdirs()
            val part = File(file.path + ".tmp")
            part.outputStream().use {
                it.write(SyncJson.encodeToString(LIST, entries).toByteArray())
                it.fd.sync()
            }
            if (!part.renameTo(file)) throw IOException("cannot replace $file")
        } catch (e: IOException) {
            log.error("cannot write down which books were deleted", e)
        }
    }

    companion object {
        const val DEFAULT_DAYS = 30
        private val log = SRLog.create("trash")
        private val LIST = ListSerializer(Entry.serializer())
        private const val DAY_MS = 24 * 3_600_000L
    }
}
