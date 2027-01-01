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

package org.eu.nl.syu.yareader.desktop

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.platform.SystemFont
import java.io.File
import java.io.IOException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.LastPage
import org.eu.nl.syu.yareader.Sharing
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.LibraryConnection
import org.eu.nl.syu.yareader.desktop.library.HtmlText
import org.eu.nl.syu.yareader.desktop.library.DesktopScreen
import org.eu.nl.syu.yareader.desktop.library.DesktopLastPage
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.desktop.sound.DesktopAudio
import org.eu.nl.syu.yareader.extensions.AppExtensions
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.library.BookDecryption
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.PlainFolder
import org.eu.nl.syu.yareader.library.SeriesSuggestions
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.PageBackgrounds
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.ScreenUnits
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.desktop.window.DesktopActions
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.licenses.LICENSES
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderFonts
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.ui.theme.PrintedText
import org.jetbrains.compose.resources.StringResource

/**
 * @param files what is installed with the program
 * @param suggestions where the answers about series are kept
 * @param mayMove whether the user likes animations
 * @param audio null for tests without it
 * @param ownExtensions null for tests without them
 */
class DesktopServices(
    override val settings: KeyValueStore,
    override val storage: BookStorage,
    private val library: LibraryAccess,
    override val decryption: BookDecryption,
    private val libraryFolder: () -> File?,
    private val files: ProgramFiles,
    override val pageBackgrounds: PageBackgrounds,
    suggestions: KeyValueStore,
    override val lastPage: LastPage = LastPage.None,
    private val screen: ScreenUnits = DesktopScreen(1f),
    private val mayMove: () -> Boolean = { true },
    private val audio: DesktopAudio? = null,
    private val ownExtensions: ExtensionManager? = null,
) : AppServices {
    override val extensions: AppExtensions get() = ownExtensions ?: AppExtensions.None
    override val extensionManager get() = checkNotNull(ownExtensions)

    override val seriesSuggestions = SeriesSuggestions(suggestions)

    override val printedText by lazy {
        val fonts = listOf("literata_regular" to FontWeight.Normal, "literata_semibold" to FontWeight.SemiBold)
        val literata = fonts.map { (name, weight) -> Font(name, checkNotNull(readResource("font/$name.ttf")), weight) }
        PrintedText(FontFamily(literata), createFontFamilyResolver())
    }

    private fun readResource(path: String): ByteArray? =
        javaClass.classLoader.getResourceAsStream("composeResources/org.eu.nl.syu.yareader.ui.resources/$path")?.use { it.readBytes() }

    @OptIn(ExperimentalTextApi::class)
    override fun pageFont(face: String): FontFamily {
        val own = ReaderFonts.files(face) ?: return FontFamily(SystemFont(face))
        return FontFamily(own.map { Font(File(files.folder, it.path), it.weight, it.style) })
    }

    override fun readLicense(name: String): String {
        val file = javaClass.getResourceAsStream("/licenses/$name") ?: files.open("licenses/$name")
        return HtmlText.of(file.use { it.reader().readText() })
    }

    override val licenses = LICENSES.filter { it.id !in NOT_ON_LINUX } + LINUX_LICENSES


    override val sharing = object : Sharing {
        // Linux has no such place
        override val canSend get() = false
        override fun sendText(text: String) = copyText(text)
        override fun sendPicture(png: ByteArray) = copyPicture(png)
        override fun copyText(text: String) = tell(DesktopActions.current.copy(text), Res.string.quote_copied)
        override fun copyPicture(png: ByteArray) = tell(DesktopActions.current.copyPicture(png), Res.string.quote_picture_copied)
        private fun tell(isDone: Boolean, message: StringResource) = showMessage(textOf(if (isDone) message else Res.string.quote_copy_failed))
    }

    override fun savePictures(folder: String, pictures: List<Pair<String, ByteArray>>): Int? {
        val library = PlainFolder(libraryFolder() ?: return null)
        return pictures.count { (name, data) ->
            try {
                library.create("images/$folder", name, data.inputStream(), data.size.toLong())
                true
            } catch (e: IOException) {
                log.error("cannot save the picture '$name'", e)
                false
            }
        }
    }

    override val audioLibrary get() = checkNotNull(audio).library
    override val audioPlayer get() = checkNotNull(audio).player

    override val areAnimationsOn get() = mayMove()

    /** Whoever imports books emits here. */
    override val libraryImports = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override fun connectToLibrary(): LibraryConnection = object : LibraryConnection, LibraryAccess by library {
        // The library stays open until the end of the program
        override fun close() = Unit
    }

    override fun settingsManager(listener: SettingsManager.OnSettingsChangeListener?) =
        SettingsManager(settings, screen, listener)

    /** For the window to show, one after another. */
    val messages = Channel<String>(Channel.UNLIMITED)

    override fun showMessage(text: String) {
        messages.trySend(text)
    }

    override fun forget(books: Collection<BookInfo>) {
        (lastPage as? DesktopLastPage)?.forget(books)
    }

    private companion object {
        val log = SRLog.create("services")
    }
}
