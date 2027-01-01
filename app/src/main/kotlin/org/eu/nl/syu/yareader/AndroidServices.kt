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

package org.eu.nl.syu.yareader

import android.content.Context
import android.graphics.Typeface
import android.widget.Toast
import androidx.core.text.HtmlCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import kotlinx.coroutines.flow.Flow
import org.eu.nl.syu.yareader.core.animationsEnabled
import org.eu.nl.syu.yareader.core.pageBackgrounds
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.LibraryConnection
import org.eu.nl.syu.yareader.extensions.AndroidExtensions
import org.eu.nl.syu.yareader.image.HasContext
import org.eu.nl.syu.yareader.image.ImageExporter
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.LibraryProcessingService
import org.eu.nl.syu.yareader.library.SeriesSuggestions
import org.eu.nl.syu.yareader.library.bookDecryption
import org.eu.nl.syu.yareader.library.bookStorage
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.PreferencesStore
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.settings.androidSettings
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderFonts
import org.eu.nl.syu.yareader.ui.theme.PrintedText
import org.eu.nl.syu.yareader.ui.screens.startup.LastBookSnapshot
import org.eu.nl.syu.yareader.audio.AndroidAudiobookFiles
import org.eu.nl.syu.yareader.audio.AudioLibrary
import org.eu.nl.syu.yareader.playback.AudioPlayer
import org.eu.nl.syu.yareader.playback.AudiobookPlayer

class AndroidServices(private val app: RuinaApplication) : AppServices, HasContext {
    override val context: Context get() = app
    override val settings: KeyValueStore by lazy { store("settings") }
    override val storage: BookStorage get() = app.bookStorage
    override val seriesSuggestions by lazy { SeriesSuggestions(store(SeriesSuggestions.STORE)) }
    override fun readLicense(name: String): String = app.assets.open("licenses/$name").use { file ->
        HtmlCompat.fromHtml(file.reader().readText(), HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
    }

    override val printedText by lazy {
        val fonts = listOf("literata_regular" to FontWeight.Normal, "literata_semibold" to FontWeight.SemiBold)
        val literata = fonts.map { (name, weight) -> Font("composeResources/org.eu.nl.syu.yareader.ui.resources/font/$name.ttf", app.assets, weight) }
        PrintedText(FontFamily(literata), createFontFamilyResolver(app))
    }
    override val pageBackgrounds get() = app.pageBackgrounds

    override fun pageFont(face: String): FontFamily = ReaderFonts.files(face)
        ?.let { files -> FontFamily(files.map { Font(it.path, app.assets, it.weight, it.style) }) }
        ?: FontFamily(Typeface.create(face, Typeface.NORMAL))

    override val extensions get() = extensionManager
    override val extensionManager get() = AndroidExtensions.get(app)
    override val decryption get() = bookDecryption(app)
    override val lastPage = object : LastPage {
        override val version get() = LastBookSnapshot.quoteVersion
        override fun readQuote(book: BookInfo) = LastBookSnapshot.readQuote(app, book)
        override fun dress(book: BookInfo, look: BookLook) = LastBookSnapshot.dress(app, book, look)
    }
    override val areAnimationsOn get() = animationsEnabled(app)
    override val libraryImports: Flow<*> get() = LibraryProcessingService.libraryChanges

    private fun store(name: String) = PreferencesStore(app, name)

    override val audioLibrary by lazy {
        AudioLibrary(::connectToLibrary, store("audiobooks"), AndroidAudiobookFiles(app) { settings.getString(PropNames.App.SYNC_DIR)?.ifEmpty { null } })
    }
    override val audioPlayer: AudiobookPlayer by lazy { AudioPlayer(app, audioLibrary) }

    override fun connectToLibrary(): LibraryConnection = DBServiceAccessor(app).also { it.bind() }

    override fun settingsManager(listener: SettingsManager.OnSettingsChangeListener?): SettingsManager = androidSettings(app, listener)

    override fun forget(books: Collection<BookInfo>) = LastBookSnapshot.forget(app, books)

    override fun savePictures(folder: String, pictures: List<Pair<String, ByteArray>>): Int? {
        val library = settings.getString(PropNames.App.SYNC_DIR)?.ifEmpty { null } ?: return null
        return ImageExporter(app).save(library.toUri(), folder, pictures)
    }

    override val sharing: Sharing by lazy { AndroidSharing(app, ::showMessage) }

    override fun showMessage(text: String) = ContextCompat.getMainExecutor(app).execute { Toast.makeText(app, text, Toast.LENGTH_LONG).show() }
}
