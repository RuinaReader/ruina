package org.eu.nl.syu.yareader.backup

import android.content.Context
import android.os.Environment
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BackupFileNames {
    const val BACKUP_DIR_NAME = "backup"
    const val AUTO_BACKUP_DIR_NAME = "autobackup"

    private const val PREFIX = "yareader"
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

    fun isAutoBackupFileName(name: String?): Boolean {
        return name?.startsWith("${PREFIX}_") == true &&
            (name.endsWith("_auto.json") || name.endsWith("_auto.json.gz"))
    }
}
