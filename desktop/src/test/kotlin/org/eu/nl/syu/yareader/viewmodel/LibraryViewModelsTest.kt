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

package org.eu.nl.syu.yareader.viewmodel

import androidx.lifecycle.ViewModelStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.db.BookFilter
import org.eu.nl.syu.yareader.db.BookFilterType
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BookSortType
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.desktop.DesktopServices
import org.eu.nl.syu.yareader.desktop.library.DesktopSync
import org.eu.nl.syu.yareader.desktop.platform.JsonFileStore
import org.eu.nl.syu.yareader.extensions.BookExtensions
import org.eu.nl.syu.yareader.library.BookDecryption
import org.eu.nl.syu.yareader.library.ImportError
import org.eu.nl.syu.yareader.library.ImportJob
import org.eu.nl.syu.yareader.library.ImportListener
import org.eu.nl.syu.yareader.library.ImportPlace
import org.eu.nl.syu.yareader.library.ItemStatus
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.settings.PropNames.App
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The logic of the screens on Linux, with a real library. */
class LibraryViewModelsTest {
    private val place = ImportPlace()
    private val home = place.temporary.parentFile
    private val services =
        DesktopServices(place.settings, place.storage, place.database, place.decryption, { place.folder.root }, JsonFileStore.open(File(home, "suggestions.json")))
    private val models = ViewModelStore()
    private lateinit var model: LibraryViewModel

    @Before
    fun start() {
        AppServices.current = services
        DeviceSync.current =
            DeviceSync(DesktopSync(place.database, place.storage, place.sources, File(home, "memory.json")) { place.folder.root })
        place.folder.write("files/a.epub", epub("Zebra", "Ann Autumn"))
        place.folder.write("files/b.epub", epub("Apple", "Bob Berry"))
        place.folder.write("files/c.epub", epub("Mango", "Ann Autumn"))
        import()
        model = newModel()
        model.refreshLibrary()
    }

    @After
    fun end() {
        onMain { models.clear() }
        place.close()
    }

    /** On the thread of the window as in the program: a view model listens from its first moment only there. */
    private fun <T> onMain(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    private fun newModel() = onMain { LibraryViewModel().also { models.put("${models.keys().size}", it) } }

    private fun <T> await(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { withTimeout(20.seconds) { block() } }

    private fun <T> StateFlow<T>.awaitUntil(isReached: (T) -> Boolean): T = await { first(isReached) }

    private fun awaitTitles(vararg titles: String, flow: StateFlow<List<BookInfo>> = model.catalogBooks) =
        assertEquals(titles.toList(), try {
            flow.awaitUntil { books -> books.map { it.title } == titles.toList() }.map { it.title }
        } catch (_: TimeoutCancellationException) {
            flow.value.map { it.title }
        })

    private fun import() {
        val listener = object : ImportListener {
            override fun isStopRequested() = false
            override fun onFound(count: Int) = Unit
            override fun onStarted(item: String) = Unit
            override fun onEncrypted(item: String, encryption: BookEncryption) = Unit
            override fun onFinished(item: String, status: ItemStatus) = Unit
            override fun onError(error: ImportError) = error("$error")
        }
        val decryption = BookDecryption(BookExtensions.None, place.settings, place.sources, place.temporary)
        val job = ImportJob(place.storage, place.database, BookExtensions.None, decryption, place.sources, place.temporary, false, listener)
        await { job.searchLibraryFolder(place.folder.tree) }
        services.libraryImports.tryEmit(Unit)
    }

    private fun epub(title: String, author: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            fun entry(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
            entry("mimetype", "application/epub+zip")
            entry("META-INF/container.xml", """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            entry("book.opf", """<?xml version="1.0"?><package version="2.0" xmlns="http://www.idpf.org/2007/opf"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:opf="http://www.idpf.org/2007/opf"><dc:title>$title</dc:title><dc:creator opf:role="aut">$author</dc:creator><dc:language>en</dc:language></metadata><manifest><item id="p" href="p.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="p"/></spine></package>""")
            entry("p.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>$title</title></head><body><p>The text of $title.</p></body></html>""")
        }
        return bytes.toByteArray()
    }

    @Test
    fun remembersTheOrder() {
        model.updateSorting(BooksSorting(BookSortType.SortByTitle, false))
        awaitTitles("Apple", "Mango", "Zebra")
        model.updateSorting(BooksSorting(BookSortType.SortByTitle, true))
        awaitTitles("Zebra", "Mango", "Apple")
        model.allAuthors.awaitUntil { it == setOf("Ann Autumn", "Bob Berry") }

        val next = newModel()
        assertEquals(BookSortType.SortByTitle, next.sorting.value.sortType)
        assertTrue(next.sorting.value.sortDesc)
    }

    @Test
    fun remembersFiltersOnlyIfWanted() {
        val filters = BookFilters().apply { add(BookFilter(BookFilterType.FilterAuthor, "Bob Berry")) }
        fun next() = newModel().filters.value.map { it.filterField to it.filterValue }

        model.updateFilters(filters)
        awaitTitles("Apple")
        model.allBooks.awaitUntil { it.size == 3 }
        assertEquals(emptyList<Any>(), next())

        place.settings.change(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_FILTER to "1")
        model.updateFilters(filters)
        assertEquals(listOf(BookFilterType.FilterAuthor to "Bob Berry"), next())

        // As released versions have written it
        place.settings.change(SettingsPrefs.PREF_KEY_LIBRARY_FILTERS to """[{"field":"FilterAuthor","value":"A \"B\""},{"field":"GONE","value":"1"}]""")
        assertEquals(listOf(BookFilterType.FilterAuthor to "A \"B\""), next())
        place.settings.change(SettingsPrefs.PREF_KEY_LIBRARY_FILTERS to "[broken")
        assertEquals(emptyList<Any>(), next())
    }

    @Test
    fun findsAndDeletesBooks() {
        model.updateSearchQuery("mang")
        awaitTitles("Mango")
        val answer = CompletableDeferred<LibraryViewModel.DeleteBooksResult>()
        model.deleteBooks(model.catalogBooks.value, saveBookInfo = false) { answer.complete(it) }
        val result = await { answer.await() }
        assertEquals(1, result.deletedCount)
        assertEquals(emptyList<BookInfo>(), result.infoDeleteFailed)
        awaitTitles()
        model.updateSearchQuery("")
        model.updateSorting(BooksSorting(BookSortType.SortByTitle, false))
        awaitTitles("Apple", "Zebra")
    }

    @Test
    fun showsWhatAnImportHasAdded() {
        model.allBooks.awaitUntil { it.size == 3 }
        place.folder.write("files/d.epub", epub("Quince", "Dora Day"))
        import()
        assertTrue(model.allBooks.awaitUntil { it.size == 4 }.any { it.title == "Quince" })
    }

    @Test
    fun asksOnlyOnceAboutASeries() {
        place.folder.write("files/s1.epub", epub("Storm 1", "Eve East"))
        place.folder.write("files/s2.epub", epub("Storm 2", "Eve East"))
        import()
        val suggestion = model.seriesSuggestions.awaitUntil { it.isNotEmpty() }.single()
        assertEquals(2, suggestion.books.size)
        model.declineSeries(suggestion)
        model.seriesSuggestions.awaitUntil { it.isEmpty() }
        assertEquals(emptyList<Any>(), services.seriesSuggestions.find(model.allBooks.value))
    }

    @Test
    fun offersTheAuthorsOfTheLibraryAsFilters() {
        val filter = onMain { LibraryFilterViewModel() }
        filter.init(BookFilters(), services.connectToLibrary())
        filter.setSelectionMode(LibraryFilterViewModel.SelectionMode.Author)
        assertEquals(setOf("Ann Autumn", "Bob Berry"), filter.handbookItems.awaitUntil { it.isNotEmpty() }.map { it.name }.toSet())
    }

    @Test
    fun keepsWhatIsChangedInTheSettings() {
        val main = onMain { MainViewModel() }
        assertFalse(main.incognitoMode.value)
        main.setIncognitoMode(true)
        main.incognitoMode.awaitUntil { it }
        assertTrue(onMain { MainViewModel() }.incognitoMode.value)
        main.updateSetting(App.SCREEN_ORIENTATION, "1")
        assertEquals("1", place.settings.getString(App.SCREEN_ORIENTATION))
    }
}
