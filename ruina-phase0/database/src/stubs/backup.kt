package org.eu.nl.syu.yareader.backup
object ReadingInfoBackup { data class ReadingHistoryEntry(val fingerprint: String, val startTime: Long, val duration: Long) }
