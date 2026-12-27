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

package org.eu.nl.syu.yareader.backup

import android.content.Context
import android.os.Environment
import java.io.File
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BackupFileNames {
    const val BACKUP_DIR_NAME = "backup"
    const val AUTO_BACKUP_DIR_NAME = "autobackup"

    private const val PREFIX = "ruina"

    /** What the app was called before: its backups are still there. */
    private const val OLD_PREFIX = "yareader"
    private const val DATE_PATTERN = "yyyy-MM-dd_HH-mm-ss"

    fun fileName(auto: Boolean = false, compressed: Boolean = true, date: Date = Date()): String {
        val timestamp = SimpleDateFormat(DATE_PATTERN, Locale.US).format(date)
        return if (auto) {
            if (compressed) {
                "${PREFIX}_${timestamp}_auto.json.gz"
            } else {
                "${PREFIX}_${timestamp}_auto.json"
            }
        } else {
            if (compressed) {
                "${PREFIX}_${timestamp}.json.gz"
            } else {
                "${PREFIX}_${timestamp}.json"
            }
        }
    }

    fun defaultExportFile(context: Context, compressed: Boolean = true, date: Date = Date()): File {
        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val exportDir = File(baseDir, BACKUP_DIR_NAME)
        return File(exportDir, fileName(false, compressed, date))
    }

    fun defaultExportPath(context: Context, compressed: Boolean = true, date: Date = Date()): String {
        return defaultExportFile(context, compressed, date).absolutePath
    }

    /** Also with what Android has added to the name: a second ending, or a number in brackets. */
    fun isAutoBackupFileName(name: String?): Boolean = autoBackupTime(name) != null

    /** When an automatic backup was made, by its name: the date of the file changes when it is copied. */
    private fun autoBackupTime(name: String?): Long? {
        val stamp = AUTO_BACKUP_NAME.matchEntire(name.orEmpty())?.groupValues?.get(1) ?: return null
        return try {
            SimpleDateFormat(DATE_PATTERN, Locale.US).parse(stamp)?.time
        } catch (_: ParseException) {
            null
        }
    }

    /**
     * The automatic backups that aren't needed any more. The newest one stays, and before it only those that
     * are about [intervalMs] apart: many that were made shortly after each other must not displace the older ones.
     *
     * @param count how many are kept.
     */
    fun outdatedAutoBackups(names: Collection<String>, count: Int, intervalMs: Long): List<String> {
        val byTime = names.mapNotNull { name -> autoBackupTime(name)?.let { name to it } }.sortedByDescending { it.second }
        var kept = 0
        var last = Long.MAX_VALUE
        return byTime.filter { (_, time) ->
            // The system doesn't start the work to the minute
            val isKept = kept < count.coerceAtLeast(1) && (kept == 0 || last - time >= intervalMs / 2)
            if (isKept) {
                kept++
                last = time
            }
            !isKept
        }.map { it.first }
    }

    private val AUTO_BACKUP_NAME = Regex("(?:$PREFIX|$OLD_PREFIX)_(\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d-\\d\\d)_auto( \\(\\d+\\))?(\\.json|\\.gz)+")
}
