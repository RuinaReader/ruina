package org.eu.nl.syu.yareader

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AutoBackupWorker(context: Context, workerParams: WorkerParameters) : Worker(context, workerParams) {

    override fun doWork(): Result {
        val appPrefs = applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val syncDirUriString = appPrefs.getString(PropNames.App.SYNC_DIR, "") ?: ""
        
        if (syncDirUriString.isEmpty()) return Result.success()

        val syncDirUri = Uri.parse(syncDirUriString)
        val root = DocumentFile.fromTreeUri(applicationContext, syncDirUri) ?: return Result.failure()
        val autoBackupDir = root.findFile("autobackup") ?: return Result.failure()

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
        val dbServiceAccessor = DBServiceAccessor(context as android.content.ContextWrapper)
        var booksList: Collection<BookInfo>? = null
        val latch = CountDownLatch(1)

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

        if (!latch.await(10, TimeUnit.SECONDS)) {
            dbServiceAccessor.unbind()
            return false
        }

        val books = booksList ?: return false

        try {
            val jsonArray = JSONArray()
            for (book in books) {
                val bookJson = JSONObject()
                bookJson.put("fingerprint", book.fileInfo.fingerprint)
                bookJson.put("fileName", book.fileInfo.fileName)
                bookJson.put("title", book.title)
                bookJson.put("authors", book.authors?.joinToString("|"))
                bookJson.put("status", book.readingStatus.ordinal)
                bookJson.put("rating", book.rating)

                val bookmarksArray = JSONArray()
                for (bm in book.allBookmarks) {
                    val bmJson = JSONObject()
                    bmJson.put("type", bm.type)
                    bmJson.put("percent", bm.percent)
                    bmJson.put("timeStamp", bm.timeStamp)
                    bmJson.put("startPos", bm.startPos)
                    bmJson.put("endPos", bm.endPos)
                    bmJson.put("titleText", bm.titleText)
                    bmJson.put("posText", bm.posText)
                    bmJson.put("commentText", bm.commentText)
                    bmJson.put("readingTime", bm.readingTime)
                    bookmarksArray.put(bmJson)
                }
                bookJson.put("bookmarks", bookmarksArray)
                jsonArray.put(bookJson)
            }

            val settingsJson = JSONObject()
            val appPrefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            for ((key, value) in appPrefs.all) {
                settingsJson.put(key, value)
            }

            val rootJson = JSONObject()
            rootJson.put("books", jsonArray)
            rootJson.put("settings", settingsJson)

            val fileName = "autobackup-${SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.US).format(Date())}.json"
            val file = autoBackupDir.createFile("application/json", fileName) ?: return false

            context.contentResolver.openOutputStream(file.uri)?.use { os ->
                BufferedWriter(OutputStreamWriter(os)).use { writer ->
                    writer.write(rootJson.toString(2))
                }
            }
            return true
        } catch (e: Exception) {
            return false
        } finally {
            dbServiceAccessor.unbind()
        }
    }

    private fun pruneOldBackups(autoBackupDir: DocumentFile, maxBackups: Int) {
        val files = autoBackupDir.listFiles()
            .filter { it.name?.startsWith("autobackup-") == true && it.name?.endsWith(".json") == true }
            .sortedBy { it.lastModified() }
        
        if (files.size > maxBackups) {
            val toDelete = files.size - maxBackups
            for (i in 0 until toDelete) {
                files[i].delete()
            }
        }
    }
}
