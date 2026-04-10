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
        pruneOldBackups(autoBackupDir, maxBackups)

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
            val file = autoBackupDir.createFile("application/json", fileName) ?: return false
            val rootJson = ReadingInfoBackup.toJson(
                books,
                sessions,
                ReadingInfoBackup.settingsToJson(context.getSharedPreferences("settings", Context.MODE_PRIVATE))
            )
            return ReadingInfoBackup.writeJson(context, file.uri, rootJson, true)
        } catch (e: Exception) {
            log.error("performBackup() failed", e)
            return false
        } finally {
            dbServiceAccessor.unbind()
        }
    }

    private fun pruneOldBackups(autoBackupDir: DocumentFile, maxBackups: Int) {
        val files = autoBackupDir.listFiles()
            .filter { BackupFileNames.isAutoBackupFileName(it.name) }
            .sortedBy { it.lastModified() }
        
        if (files.size > maxBackups) {
            val toDelete = files.size - maxBackups
            for (i in 0 until toDelete) {
                files[i].delete()
            }
        }
    }
}
