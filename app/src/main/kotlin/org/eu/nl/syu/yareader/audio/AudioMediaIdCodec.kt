/*
 * book reader based on crengine-ng
 * Copyright (C) 2026 by LXReader contributors
 */

package org.eu.nl.syu.yareader.audio

object AudioMediaIdCodec {
    private const val SEPARATOR = ":"

    fun encode(audiobookId: Long, chapterIndex: Int): String = "$audiobookId$SEPARATOR$chapterIndex"

    fun decode(mediaId: String?): Pair<Long, Int>? {
        if (mediaId.isNullOrBlank()) return null
        val parts = mediaId.split(SEPARATOR, limit = 2)
        if (parts.size != 2) return null
        val bookId = parts[0].toLongOrNull() ?: return null
        val chapterIndex = parts[1].toIntOrNull() ?: return null
        return bookId to chapterIndex
    }
}
