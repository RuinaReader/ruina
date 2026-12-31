/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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
package org.eu.nl.syu.yareader.sync

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** For each device that has changed a value: which of its changes is the last one that is contained in it. */
typealias Versions = Map<String, Long>

/**
 * A value together with its history, so that it can be told whether another device has changed the same
 * value without knowing about this change.
 *
 * @property at when it was changed, for people; clocks differ too much to decide anything with it alone.
 */
@Serializable
data class Stamped<T>(val value: T, val versions: Versions = emptyMap(), val at: Long = 0L)

/** A place in the text. It is the same on every screen and with every font, unlike the number of a page. */
@Serializable
data class Place(
    val startPos: String,
    val percent: Int,
    val endPos: String? = null,
    val chapter: String? = null,
    /** "42/300", as it was on the device where it was read. */
    val pageCounter: String? = null
) {
    /** How much of the book one page is, in hundredths of a percent. */
    val pageShare: Int
        get() = pageCounter?.substringAfter('/', "")?.trim()?.toIntOrNull()?.takeIf { it > 0 }?.let { 10000 / it } ?: 30
}

/** A bookmark or a note. */
@Serializable
data class Mark(
    val type: Int,
    val startPos: String,
    val endPos: String? = null,
    val percent: Int = 0,
    val timeStamp: Long = 0L,
    val chapter: String? = null,
    val posText: String? = null,
    val snippet: String? = null,
    val comment: String? = null
)

/** What can be edited about a book. */
@Serializable
data class About(
    val title: String? = null,
    val authors: List<String> = emptyList(),
    val series: String? = null,
    val seriesNumber: Int? = null
)

/** How long a book has been read on one device. Only that device changes it. */
@Serializable
data class ReadingShare(val duration: Long, val version: Long)

/** How much was read in a session, see [org.eu.nl.syu.yareader.reader.ReadingSession]. */
@Serializable
data class Pace(val words: Int, val time: Long)

/** Everything that is shared about one book. */
@Serializable
data class BookState(
    val fileName: String? = null,
    val about: Stamped<About> = Stamped(About()),
    val position: Stamped<Place?> = Stamped(null),
    val status: Stamped<Int> = Stamped(0),
    val rating: Stamped<Int> = Stamped(0),
    /** By what makes a bookmark unique; null for one that has been deleted. */
    val marks: Map<String, Stamped<Mark?>> = emptyMap(),
    /** By device. */
    val readingTime: Map<String, ReadingShare> = emptyMap(),
    /** Start and duration; [DELETED] for one that has been deleted. */
    val sessions: Map<Long, Long> = emptyMap(),
    /** By the start of the session, for those where it is known. Not there in files of versions up to 870. */
    val pace: Map<Long, Pace> = emptyMap(),
    /** Whether the user has removed the book from the library. */
    val removed: Stamped<Boolean> = Stamped(false),
    /** The user has picked the book, to be on all devices. */
    val chosen: Stamped<Boolean> = Stamped(false),
    /**
     * The devices that shall delete the book as well. They are named one by one: a device that is connected later has the
     * book for a reason of its own.
     */
    val deleteFrom: Stamped<Set<String>> = Stamped(emptySet())
) {
    val totalReadingTime: Long
        get() = readingTime.values.sumOf { it.duration }.coerceAtLeast(0L)

    /** It was never read or changed, or only its removal is known. */
    val isBlank: Boolean
        get() = position.value == null && marks.isEmpty() && readingTime.isEmpty() && about.versions.isEmpty() &&
            status.versions.isEmpty() && rating.versions.isEmpty()

    companion object {
        const val DELETED = -1L
    }
}

/** What the user has chosen to stand for a series: one of these. */
@Serializable
data class SeriesLook(
    /** The fingerprint of the book whose cover it is. */
    val book: String? = null,
    /** The SHA-256 of a picture, which is in a file of its own. */
    val picture: String? = null
)

/** What one device knows. Every device writes its own, and only reads those of the others. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class DeviceState(
    @EncodeDefault val format: Int = FORMAT,
    val device: String,
    val name: String,
    val updatedAt: Long = 0L,
    /** Grows with each time the file is written. Not there in files of versions up to 624. */
    val revision: Long = 0L,
    /** What to draw for it: "phone" or "tablet". */
    val kind: String? = null,
    /** The code of the app icon that is chosen there. */
    val icon: String? = null,
    /** By fingerprint. */
    val books: Map<String, BookState> = emptyMap(),
    /** The icons of series, by name; null for one that has been taken away. */
    val series: Map<String, Stamped<SeriesLook?>> = emptyMap()
) {
    companion object {
        /** Has to be raised when an older version of the app would misunderstand the file. */
        const val FORMAT = 1
    }
}

val SyncJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}
