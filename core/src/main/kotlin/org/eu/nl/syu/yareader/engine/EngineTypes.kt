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

package org.eu.nl.syu.yareader.engine

import java.io.File

/** Result of [EngineDocument.updateCache]. */
enum class CacheUpdateResult {
    /** All data is saved */
    DONE,

    /** Interrupted by the timeout, call again to continue */
    TIMEOUT,

    ERROR
}

enum class EngineFontFamily {
    ANY,
    SERIF,
    SANS_SERIF,
    CURSIVE,
    FANTASY,
    MONOSPACE
}

enum class BatteryCharger {
    None, AC, USB, Wireless
}

enum class BatteryState {
    NoBattery, Discharging, Charging
}

/**
 * How an engine parses and lays out a book. Stored per book, so that an update of the engine
 * does not move the positions in books that were opened before.
 *
 * The numbers have a meaning only for the engine that made them, but the engine is not stored with them:
 * a build with another engine gets the numbers of the previous one. The [domVersion] 0 is reserved for
 * a legacy mode with [blockRenderingFlags] 0, and 0 also means "not set" when a saved book is updated.
 */
data class EngineRenderingMode(
    val domVersion: Int,
    val blockRenderingFlags: Int
)

/**
 * Memory for one picture that the engine draws into: 32 bits for each pixel (RGBA), rows of [width] × 4 bytes.
 * On Android it can also be a bitmap with 16 bits.
 */
@UsedInJNI
interface PixelTarget {
    val width: Int
    val height: Int

    /** What the native code of this platform can draw into. On Android a Bitmap. */
    val platformObject: Any
}

/** For pictures whose size only the engine knows, such as covers. */
@UsedInJNI
fun interface PixelAllocator {
    /** Null if there is not enough memory. */
    fun allocate(width: Int, height: Int): PixelTarget?
}

/** A place on the page or in the document, in pixels. The engine writes into it. */
@UsedInJNI
data class PagePoint(var x: Int = 0, var y: Int = 0)

/** What the page keeps free at its edges, in pixels. */
data class PageInsets(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    companion object {
        val NONE = PageInsets(0, 0, 0, 0)
    }
}

/**
 * Where an engine has its files.
 *
 * @property data of the app: fonts and hyphenation dictionaries are in it. Must be there and writable.
 * @property cache can be emptied by the system at any time.
 * @property pdfFonts the standard fonts, which a PDF may use without having them in it. Only asked for if the
 * engine reads PDF.
 */
class EngineFolders(val data: File, val cache: File, val pdfFonts: () -> File?)

/** The file of a book, as the engine gets it. */
sealed interface EngineInput {
    /** "sha256:…" of the whole file, if the app knows it. Then the engine doesn't have to read all of the file for it. */
    val fingerprint: String? get() = null

    class InMemory(val bytes: ByteArray) : EngineInput

    /** HTML and Markdown can have their pictures in files beside it, if [file] has the name of the book. */
    class OnDisk(val file: File, override val fingerprint: String? = null) : EngineInput

    /**
     * A file that is open already and has no path that the app may use, given by its number (file descriptor). It has to
     * stay open until loading is done; an engine that goes on reading makes a duplicate.
     */
    class Opened(val descriptor: Int, override val fingerprint: String? = null) : EngineInput
}

/** What the engine knows about the file of an open book. Where that file is, only the app knows. */
@UsedInJNI
class LoadedFile {
    /** The name of the book inside of the archive, with folders; null if the file isn't an archive */
    var entryInArchive: String? = null

    /** Of the book, unpacked */
    var size = 0L

    /** Of the book in the archive, else 0 */
    var packedSize = 0L
    var archiveSize = 0L
}

/** A book that was not opened for it, see [ReaderEngineProvider.readDetails]. */
class BookDetails(val file: LoadedFile, val cover: ByteArray?)
