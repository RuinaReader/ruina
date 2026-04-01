package org.eu.nl.syu.yareader.backup

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BackupFileNames {
    const val BACKUP_DIR_NAME = "backup"
    const val AUTO_BACKUP_DIR_NAME = "autobackup"

    private const val PREFIX = "yareader"
    private const val DATE_PATTERN = "yyyy-MM-dd_HH-mm-ss"

    fun fileName(auto: Boolean = false, date: Date = Date()): String {
        val timestamp = SimpleDateFormat(DATE_PATTERN, Locale.US).format(date)
        return if (auto) {
            "${PREFIX}_${timestamp}_auto.json"
        } else {
            "${PREFIX}_${timestamp}.json"
        }
    }

    fun isAutoBackupFileName(name: String?): Boolean {
        return name?.startsWith("${PREFIX}_") == true && name.endsWith("_auto.json")
    }
}
