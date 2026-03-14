package io.gitlab.coolreader_ng.project_s

data class ReadingSession(
    val id: Long = 0,
    val bookId: Long,
    val startTime: Long,
    val duration: Long
)
