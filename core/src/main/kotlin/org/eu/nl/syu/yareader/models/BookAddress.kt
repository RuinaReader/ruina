/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.models

import java.net.URLDecoder

/**
 * Where a book is. In the database, in backups and between devices this is a text, and only this class knows what it means:
 *
 * - `stream:/files/book.epub`: a file of the library folder, the same on all devices
 * - `/Books/book.epub`: a normal file, also one of the app's own copies
 * - `content://…`: given by another Android app
 * - `restored://…`: known from a backup, without a file
 * - `left:…`: was in a library folder that the user has left for another one
 * - `/Books/pack.zip@/one.fb2`: a book in an archive, which can be in all these places
 */
class BookAddress private constructor(
    val place: Place,
    val entryInArchive: String?,
    /** An address of the database gives exactly the same text back, also one that an older version has written. */
    private val text: String,
) {
    constructor(place: Place, entryInArchive: String? = null) : this(place, entryInArchive, textOf(place, entryInArchive))

    sealed interface Place {
        /** Below the library folder, as in "files/novels/book.epub". */
        data class InLibrary(val path: String) : Place

        data class OnDevice(val path: String) : Place

        data class FromOutside(val address: String) : Place

        data class Nowhere(val fingerprint: String) : Place

        /**
         * In a former library folder. Another file can have its path in the folder of today.
         *
         * @property before the id of the book and its address, as only the database makes it
         */
        data class Left(val before: String) : Place
    }

    val isInLibrary get() = place is Place.InLibrary

    /** The file itself: of a book in an archive, that is the archive. */
    val file: BookAddress get() = if (entryInArchive == null) this else BookAddress(place, null, text.substringBefore(ARCHIVE))

    /** For the database. */
    fun toText(): String = text

    /** As this version writes it, which is the same for all addresses that are equal. */
    fun toNormalText(): String = textOf(place, entryInArchive)

    /** What the file is called, or the book in an archive. Android apps give any name, also none that says something. */
    val fileName: String
        get() = (entryInArchive ?: when (place) {
            is Place.InLibrary -> place.path
            is Place.OnDevice -> place.path
            is Place.FromOutside -> decoded(place.address)
            is Place.Nowhere -> ""
            is Place.Left -> place.before
        }).substringAfterLast('/')

    /** Another book of the same archive. */
    fun withEntry(entry: String) = BookAddress(place, entry, file.text + ARCHIVE + entry)

    override fun toString() = text

    /** Old ways to write an address don't make it another one. */
    override fun equals(other: Any?) = other is BookAddress && place == other.place && entryInArchive == other.entryInArchive

    override fun hashCode() = 31 * place.hashCode() + entryInArchive.hashCode()

    companion object {
        internal const val LIBRARY = "stream:/"
        private const val BACKUP = "restored://"
        private const val OUTSIDE = "content:"
        internal const val LEFT = "left:"
        private const val ARCHIVE = "@/"

        fun parse(text: String): BookAddress {
            val file = text.substringBefore(ARCHIVE)
            return BookAddress(placeOf(file), if (file.length == text.length) null else text.substring(file.length + ARCHIVE.length), text)
        }

        fun inLibrary(path: String) = BookAddress(Place.InLibrary(path))

        private fun decoded(address: String) = try {
            URLDecoder.decode(address.replace("+", "%2B"), "UTF-8")
        } catch (_: IllegalArgumentException) {
            address
        }

        private fun placeOf(text: String): Place = when {
            text.startsWith(LIBRARY) -> Place.InLibrary(text.substring(LIBRARY.length).trimStart('/'))
            // Older versions wrote it through Java's files, which put a slash in front
            text.startsWith("/$LIBRARY") -> Place.InLibrary(text.substring(LIBRARY.length + 1).trimStart('/'))
            text.startsWith(BACKUP) -> Place.Nowhere(text.substring(BACKUP.length))
            text.startsWith(OUTSIDE) -> Place.FromOutside(text)
            text.startsWith(LEFT) -> Place.Left(text.substring(LEFT.length))
            else -> Place.OnDevice(text)
        }

        private fun placeText(place: Place) = when (place) {
            is Place.InLibrary -> LIBRARY + place.path
            is Place.OnDevice -> place.path
            is Place.FromOutside -> place.address
            is Place.Nowhere -> BACKUP + place.fingerprint
            is Place.Left -> LEFT + place.before
        }

        private fun textOf(place: Place, entryInArchive: String?) =
            if (entryInArchive == null) placeText(place) else placeText(place) + ARCHIVE + entryInArchive
    }
}
