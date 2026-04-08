package org.eu.nl.syu.yareader.reader

data class ReadingSession(
    val id: Long = 0,
    val bookId: Long,
    val startTime: Long,
    val duration: Long
)
