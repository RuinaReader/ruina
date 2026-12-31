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
package org.eu.nl.syu.yareader.sync

import java.io.File
import java.io.IOException
import kotlinx.serialization.KSerializer
import org.eu.nl.syu.yareader.core.SRLog

/**
 * Reads and writes local sync state files (`memory.json`, `direct.json`) without ever silently discarding a device's
 * identity if the file gets damaged. Keeps the last good copy as `.bak`, and preserves any unreadable file as `.damaged`.
 */
internal object StateFiles {
    private val log = SRLog.create("statefiles")

    /** @return Pair(value, wasMainFileValid), or null if neither the file nor `.bak` could be read. */
    fun <T> read(file: File, serializer: KSerializer<T>, what: String): Pair<T, Boolean>? {
        if (file.exists()) {
            try {
                return SyncJson.decodeFromString(serializer, file.readText()) to true
            } catch (e: Exception) {
                log.error("cannot read $what ($file); saving damaged copy", e)
                saveDamaged(file)
            }
        }
        val backup = File(file.path + ".bak")
        if (backup.exists()) {
            try {
                val recovered = SyncJson.decodeFromString(serializer, backup.readText())
                log.warn("recovered $what from ${backup.name}")
                return recovered to false
            } catch (e: Exception) {
                log.error("cannot read backup of $what ($backup)", e)
            }
        }
        return null
    }

    /** Atomically writes [file], keeping the previous valid file as `.bak`. */
    @Throws(IOException::class)
    fun <T> write(file: File, serializer: KSerializer<T>, value: T, backupPrevious: Boolean) {
        file.parentFile?.mkdirs()
        val data = SyncJson.encodeToString(serializer, value).toByteArray()
        val part = File(file.path + ".tmp")
        part.outputStream().use {
            it.write(data)
            it.fd.sync()
        }
        if (backupPrevious && file.exists()) {
            val backup = File(file.path + ".bak")
            val bakPart = File(backup.path + ".tmp")
            try {
                file.inputStream().use { input ->
                    bakPart.outputStream().use { output ->
                        input.copyTo(output)
                        output.fd.sync()
                    }
                }
                if (!bakPart.renameTo(backup)) bakPart.delete()
            } catch (e: IOException) {
                bakPart.delete()
                log.warn("cannot update backup of ${file.name}: ${e.message}")
            }
        }
        if (!part.renameTo(file)) throw IOException("cannot replace $file")
    }

    private fun saveDamaged(file: File) {
        try {
            val damaged = File(file.path + ".damaged")
            file.copyTo(damaged, overwrite = true)
        } catch (e: IOException) {
            log.warn("cannot copy damaged ${file.name}: ${e.message}")
        }
    }
}
