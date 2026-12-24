/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 * Modified by YAReader Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

package org.eu.nl.syu.yareader.helpers

import android.content.Context
import android.os.Environment
import java.io.File

/**
 * External storage enumerator
 */
object StorageEnumerator {

    data class StorageEntry(val label: String, val shortcut: String, val path: String)

    val storageEntries: List<StorageEntry>
        get() = mStorageEntries

    // Replaced as a whole, never modified in place, so it can be read while a scan is running.
    @Volatile
    private var mStorageEntries: List<StorageEntry> = emptyList()

    fun clear() {
        mStorageEntries = emptyList()
    }

    fun scan(context: Context) {
        val entries = ArrayList<StorageEntry>()
        val externalDirs = context.getExternalFilesDirs(Environment.DIRECTORY_DOWNLOADS)
        var index = 0
        for (dir in externalDirs) {
            if (null != dir) {
                val path = dir.absolutePath
                val pos = path.indexOf("/Android/data/")
                if (pos > 0) {
                    val storagePath = path.substring(0, pos)
                    entries.add(createEntry(index++, storagePath))
                }
            }
        }
        mStorageEntries = entries
    }

    /**
     * @param shortcut File system shortcut that return application "Files" by Google (package="com.android.externalstorage.documents")
     *                 "primary" for internal storage,
     *                 "XXXX-XXXX" (file system serial number) for any external storage like sdcard, usb disk, etc.
     * @return path to mount root for given file system if found, null otherwise.
     */
    fun byShortcut(shortcut: String): String? {
        for (entry in mStorageEntries) {
            if (shortcut == entry.shortcut)
                return entry.path
        }
        return null
    }

    private fun createEntry(index: Int, path: String): StorageEntry {
        var label = "?"
        var shortcut = "?"
        if (0 == index) {
            // Primary storage
            label = "Primary"
            shortcut = "primary"
        } else {
            // External SD-card, etc
            label = "External${index}"
            var mpath = path.trim()
            while (mpath.isNotEmpty() && mpath.last() == File.separatorChar)
                mpath = mpath.substring(0, mpath.length - 1)
            val pos = mpath.lastIndexOf(File.separatorChar)
            shortcut = if (pos > 0) mpath.substring(pos + 1) else mpath
        }
        return StorageEntry(label, shortcut, path)
    }
}
