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

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.SyncJson
import org.eu.nl.syu.yareader.sync.SyncStore
import java.io.File
import java.io.IOException

/**
 * Deleted books are kept in a folder beside the others for a while.
 *
 * Only what is in the list here is ever deleted by itself. In the folder there may be files from before there was a list,
 * and nobody was told that those would go.
 */
object Trash {
    /** Below the folder the user has chosen. */
    const val FOLDER = "removed"
    const val DEFAULT_DAYS = 30

    /**
     * @property name in the folder of the deleted books.
     * @property path where it was, below the folder for books.
     */
    @Serializable
    data class Entry(val name: String, val path: String, val title: String? = null, val at: Long = 0L, val size: Long = 0L)

    private val log = SRLog.create("trash")
    private val _entries = MutableStateFlow<List<Entry>?>(null)

    /** The last deleted first; null as long as it isn't loaded. */
    val entries: StateFlow<List<Entry>?> = _entries.asStateFlow()

    @Synchronized
    fun load(context: Context): List<Entry> = _entries.value ?: read(context).also { _entries.value = it }

    /** @return how many days books are kept; 0 without an end. */
    fun days(context: Context): Int =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(PropNames.App.TRASH_DAYS, null)?.toIntOrNull()?.coerceAtLeast(0) ?: DEFAULT_DAYS

    @Synchronized
    fun add(context: Context, name: String, path: String, title: String?, size: Long) =
        save(context, listOf(Entry(name, path, title, System.currentTimeMillis(), size)) + load(context).filter { it.name != name })

    /**
     * Puts a book back to where it was. It still has to be added to the library.
     *
     * @return false if it isn't there any more, or can't be copied.
     */
    @Synchronized
    fun restore(context: Context, entry: Entry): Boolean {
        val uri = SyncFolder.uri(context) ?: return false
        val file = find(context, entry) ?: return false.also { forget(context, listOf(entry)) }
        val copy = File(context.cacheDir, "restored.part")
        try {
            val input = context.contentResolver.openInputStream(file.uri) ?: return false
            val size = input.use { from -> copy.outputStream().use { from.copyTo(it) } }
            if (file.length() > 0 && size != file.length()) return false
            val store = SyncStore.open(context, uri) ?: return false
            store.addBook(copy, entry.path)
        } catch (e: IOException) {
            log.error("cannot bring back a book", e)
            return false
        } finally {
            copy.delete()
        }
        file.delete()
        forget(context, listOf(entry))
        return true
    }

    /** Deletes these for good. */
    @Synchronized
    fun delete(context: Context, entries: Collection<Entry>) {
        val gone = entries.filter { entry -> find(context, entry)?.delete() != false }
        forget(context, gone)
        log.info("${gone.size} of ${entries.size} deleted books are gone for good")
    }

    /** Deletes what has been here for longer than the user wants. */
    fun clean(context: Context) {
        val days = days(context)
        if (days == 0) return
        val now = System.currentTimeMillis()
        // A clock that was wrong for a moment must not cost anybody a book
        val old = load(context).filter { it.at in 1..now - days * DAY_MS }
        if (old.isNotEmpty()) delete(context, old)
    }

    /** @return null if it is gone, or if the folder can't be used. */
    private fun find(context: Context, entry: Entry): DocumentFile? =
        SyncFolder.uri(context)?.let { DocumentFile.fromTreeUri(context, it) }?.findFile(FOLDER)?.findFile(entry.name)?.takeIf { it.isFile }

    private fun forget(context: Context, entries: Collection<Entry>) = save(context, load(context) - entries.toSet())

    private fun file(context: Context) = File(context.noBackupFilesDir, "trash.json")

    private fun read(context: Context): List<Entry> = try {
        file(context).takeIf { it.exists() }?.let { SyncJson.decodeFromString(LIST, it.readText()) }.orEmpty()
    } catch (e: Exception) {
        log.error("cannot read which books were deleted", e)
        emptyList()
    }

    private fun save(context: Context, entries: List<Entry>) {
        _entries.value = entries
        try {
            val file = file(context)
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

    private val LIST = ListSerializer(Entry.serializer())
    private const val DAY_MS = 24 * 3_600_000L
}
