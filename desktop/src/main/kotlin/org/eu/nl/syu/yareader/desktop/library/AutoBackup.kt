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

package org.eu.nl.syu.yareader.desktop.library

import java.io.File
import java.util.Date
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.backup.Backup
import org.eu.nl.syu.yareader.backup.BackupFileNames
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.PropNames

/**
 * Makes backups as often as the settings want it, in the folder where a phone has its own.
 *
 * @param memory knows when the last one was made: other devices may use the same folder
 */
class AutoBackup(private val backup: Backup, private val settings: KeyValueStore, private val memory: KeyValueStore, private val library: () -> File?) {

    /** @return false if it wasn't time for one, or if it didn't work. Then the next call tries it again */
    suspend fun makeIfDue(now: Long = System.currentTimeMillis()): Boolean = withContext(Dispatchers.IO) {
        val interval = BackupFileNames.autoBackupInterval(settings.getString(PropNames.App.SYNC_BACKUP_FREQUENCY)).minutes.inWholeMilliseconds
        // Without the folder, its drive may be somewhere else
        val folder = library()?.takeIf { it.isDirectory }?.let { File(it, BackupFileNames.AUTO_BACKUP_DIR_NAME) }
        val last = memory.getString(LAST)?.toLongOrNull()
        if (interval == 0L || folder == null || last != null && now - last in 0 until interval) return@withContext false

        val contents = backup.make()
        if (contents.books.isEmpty()) return@withContext false
        val device = backup.deviceMark()
        if (!contents.writeTo(File(folder, BackupFileNames.fileName(auto = true, date = Date(now), device = device)))) return@withContext false
        memory.change(LAST to now.toString())

        val count = settings.getString(PropNames.App.SYNC_BACKUP_COUNT)?.toIntOrNull() ?: 5
        val outdated = BackupFileNames.outdatedAutoBackups(folder.list().orEmpty().toList(), count, interval, device)
        for (name in outdated) File(folder, name).delete()
        log.info("a backup was made, ${outdated.size} old ones deleted")
        true
    }

    private companion object {
        const val LAST = "last.auto.backup"
        val log = SRLog.create("auto_backup")
    }
}
