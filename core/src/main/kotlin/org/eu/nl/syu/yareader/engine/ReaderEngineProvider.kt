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

import java.util.zip.ZipEntry

/**
 * Entry point of a reader engine.
 *
 * Exactly one engine is compiled into the app, chosen by the Gradle property `readerEngine`.
 * Its sources are in `app/src/engines/<readerEngine>/kotlin` and must define, in this package:
 *
 *     val activeReaderEngine: ReaderEngineProvider
 *
 * Only the start of the app uses that name, to fill [ReaderEngines]. All other code asks [ReaderEngines].
 *
 * Reading positions and bookmarks are saved as the engine made them. An engine that can't read those
 * of another engine must reject them ([EngineDocument.goToPosition] returns false), not fail.
 */
interface ReaderEngineProvider {

    fun createEngine(): ReaderEngine

    /**
     * Create a document object. Can be called on any thread;
     * [EngineDocument.createDocView] must follow on the 'BackgroundThread' thread.
     */
    fun createDocument(): EngineDocument

    /** Rendering mode for books that are opened for the first time */
    val defaultRenderingMode: EngineRenderingMode

    /** Rendering mode compatible with old versions of the engine, null if there is none */
    val legacyRenderingMode: EngineRenderingMode?

    fun isLegacyRenderingMode(mode: EngineRenderingMode): Boolean

    /** Files in an archive. The engine may support more formats than zip. */
    fun getArchiveItems(archivePath: String?): List<ZipEntry>

    fun getAvailableFontWeight(fontFace: String): IntArray

    fun getAvailableSynthFontWeight(): IntArray

    /** Name of the language for the user, empty if unknown. */
    fun getHumanReadableLocaleName(langTag: String): String
}

/**
 * Where the native library of the engine is. Set before the engine is used for the first time. Null where the system finds it
 * by its name, as Android does.
 */
@Volatile
var libraryFile: java.io.File? = null

/** The engine in use. It is set once at the start of the app, so that shared code doesn't depend on an engine's sources. */
object ReaderEngines {
    lateinit var active: ReaderEngineProvider
}
