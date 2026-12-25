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
import android.content.ContextWrapper
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.ReadingSession
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AutoBackupWorker(context: Context, workerParams: WorkerParameters) : Worker(context, workerParams) {
    private val log = SRLog.create("auto_backup")

    override fun doWork(): Result {
        val appPrefs = applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val syncDirUriString = appPrefs.getString(PropNames.App.SYNC_DIR, "") ?: ""
        
        if (syncDirUriString.isEmpty()) return Result.success()

        val syncDirUri = Uri.parse(syncDirUriString)
        val root = DocumentFile.fromTreeUri(applicationContext, syncDirUri) ?: return Result.failure()
        val autoBackupDir = root.findFile(BackupFileNames.AUTO_BACKUP_DIR_NAME) ?: root.createDirectory(BackupFileNames.AUTO_BACKUP_DIR_NAME) ?: return Result.failure()

        // Perform backup
        val success = performBackup(autoBackupDir)
        if (!success) return Result.retry()

        // Prune old backups
        val maxBackups = appPrefs.getString(PropNames.App.SYNC_BACKUP_COUNT, "5")?.toIntOrNull() ?: 5
        pruneOldBackups(autoBackupDir, maxBackups, intervalOf(appPrefs.getString(PropNames.App.SYNC_BACKUP_FREQUENCY, "0")))

        return Result.success()
    }

    private fun performBackup(autoBackupDir: DocumentFile): Boolean {
        // We need to access DBService to get reading info.
        // Since we are in a worker, we should probably do this synchronously if possible or use a latch.
        val context = applicationContext
        val dbServiceAccessor = DBServiceAccessor(context as ContextWrapper)
        var booksList: Collection<BookInfo>? = null
        val latch = CountDownLatch(1)

        try {
            dbServiceAccessor.bind()

            dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
                override fun run(binder: DBServiceBinder) {
                    binder.loadAllReadingInfo(object : DBService.BooksLoadingCallback {
                        override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                            booksList = books
                            latch.countDown()
                        }
                    })
                }
            })

            if (!latch.await(30, TimeUnit.SECONDS)) {
                log.warn("performBackup() timed out waiting for DB service")
                return false
            }

            val books = booksList ?: run {
                log.warn("performBackup() did not receive any book data from DB service")
                return false
            }

            var sessionsList: List<ReadingSession>? = null
            val sessionsLatch = CountDownLatch(1)
            dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
                override fun run(binder: DBServiceBinder) {
                    binder.loadGlobalReadingHistory(object : DBService.ReadingSessionsLoadingCallback {
                        override fun onSessionsLoaded(sessions: List<ReadingSession>) {
                            sessionsList = sessions
                            sessionsLatch.countDown()
                        }
                    })
                }
            })
            if (!sessionsLatch.await(30, TimeUnit.SECONDS)) {
                log.warn("performBackup() timed out waiting for reading history")
                return false
            }

            val fingerprintByBookId = books.mapNotNull { book ->
                val bookId = book.id ?: return@mapNotNull null
                val fingerprint = book.fileInfo.fingerprint ?: return@mapNotNull null
                bookId to fingerprint
            }.toMap()
            val sessions = (sessionsList ?: emptyList()).mapNotNull { session ->
                val fingerprint = fingerprintByBookId[session.bookId] ?: return@mapNotNull null
                ReadingInfoBackup.ReadingHistoryEntry(fingerprint, session.startTime, session.duration)
            }

            val fileName = BackupFileNames.fileName(auto = true, compressed = true)
            // With another type Android would add an ending of its own to the name
            val file = autoBackupDir.createFile("application/gzip", fileName) ?: return false
            val rootJson = ReadingInfoBackup.toJson(
                books,
                sessions,
                ReadingInfoBackup.settingsToJson(context.getSharedPreferences("settings", Context.MODE_PRIVATE))
            )
            val isWritten = ReadingInfoBackup.writeJson(context, file.uri, rootJson, true)
            // It will be tried again, under another name
            if (!isWritten) file.delete()
            return isWritten
        } catch (e: Exception) {
            log.error("performBackup() failed", e)
            return false
        } finally {
            dbServiceAccessor.unbind()
        }
    }

    private fun pruneOldBackups(folder: DocumentFile, count: Int, intervalMinutes: Long) {
        val files = folder.listFiles().mapNotNull { file -> file.name?.let { it to file } }.toMap()
        val outdated = BackupFileNames.outdatedAutoBackups(files.keys, count, TimeUnit.MINUTES.toMillis(intervalMinutes))
        for (name in outdated) files[name]?.delete()
        if (outdated.isNotEmpty()) log.info("${outdated.size} old backups deleted")
    }

    companion object {
        private const val NAME = "auto_backup"

        /** @param frequency what is chosen in the settings; 0 for no automatic backups. */
        private fun intervalOf(frequency: String?): Long = when (frequency?.toIntOrNull()) {
            1 -> 6 * 60L
            2 -> 12 * 60L
            3 -> 24 * 60L
            4 -> 2 * 24 * 60L
            5 -> 7 * 24 * 60L
            else -> 0L
        }

        /** Can be called at any time: work that is planned already keeps its time, unless the interval is another one. */
        fun schedule(context: Context, frequency: String?) {
            val manager = WorkManager.getInstance(context)
            val interval = intervalOf(frequency)
            if (interval == 0L) {
                manager.cancelUniqueWork(NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(interval, TimeUnit.MINUTES).build()
            manager.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
