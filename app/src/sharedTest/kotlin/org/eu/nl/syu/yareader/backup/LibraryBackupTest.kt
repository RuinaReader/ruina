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

package org.eu.nl.syu.yareader.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.io.encoding.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitFindBooks
import org.eu.nl.syu.yareader.db.awaitGlobalReadingHistory
import org.eu.nl.syu.yareader.db.awaitLoadSeriesIcons
import org.eu.nl.syu.yareader.db.awaitLoadSeriesPicture
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBookInfo
import org.eu.nl.syu.yareader.db.awaitRenameSeries
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.db.awaitSaveReadingSession
import org.eu.nl.syu.yareader.db.awaitSaveSeriesIcon
import org.eu.nl.syu.yareader.library.ImportPlace
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.ReadingSession
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.ScreenUnits
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.sync.SyncPlatform
import org.eu.nl.syu.yareader.sync.SyncStore
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Backups of a real library, and what is restored from them. */
class LibraryBackupTest {
    private lateinit var place: ImportPlace
    private lateinit var backup: Backup
    private lateinit var sync: DeviceSync
    private val library: LibraryAccess get() = place.database
    private val pendingFile get() = File(place.temporary, "pending.json")

    private object Phone : BackupDevice {
        override val isPhone get() = true
        override val screen = object : ScreenUnits {
            override val smallestWidthDp get() = 400
            override fun dpToPx(dp: Int) = dp * 3f
            override fun spToPx(sp: Float) = sp * 3f
        }
        override suspend fun find(setting: String, name: String) = name
    }

    /** Nothing is exchanged. */
    private inner class NoSync : SyncPlatform {
        override val memoryFile = File(place.temporary, "memory.json")
        override val defaultName get() = "test"
        override val kind get() = "phone"
        override val icon get() = null
        override val storage get() = place.storage
        override val sources get() = place.sources
        override fun openStore(): SyncStore? = null
        override fun connect(): SyncPlatform.Connection = object : SyncPlatform.Connection, LibraryAccess by library {
            override suspend fun awaitReady() = true
            override fun close() = Unit
        }
        override suspend fun onBooksRemoved(library: LibraryAccess, books: Collection<BookInfo>) = Unit
    }

    @Before
    fun prepare() {
        place = ImportPlace()
        place.temporary.mkdirs()
        sync = DeviceSync(NoSync())
        backup = Backup(library, place.settings, Phone, sync, pendingFile)
        empty()
    }

    @After
    fun cleanUp() {
        place.temporary.deleteRecursively()
        place.close()
    }

    private fun <T> await(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }

    private fun books() = await { library.awaitBookList(BooksSorting(), BookFilters()) }.toList()
    private fun book(title: String): BookInfo {
        val id = books().single { it.title == title }.id
        return await { library.awaitFindBooks(BookInfo().apply { this.id = id }) }.single()
    }

    /** As a new device. */
    private fun empty() {
        await { library.awaitRemoveMultipleBookInfo(books()) }
        place.settings.change(place.settings.all.mapValues { null })
        assertTrue(books().isEmpty())
    }

    private fun add(title: String, series: String? = null, percent: Int? = null) = await {
        assertTrue(library.awaitSaveBookInfo(BookInfo().apply {
            fileInfo.address = BookAddress(BookAddress.Place.InLibrary("files/$title.fb2"))
            fileInfo.fileName = "$title.fb2"
            fileInfo.fingerprint = "fingerprint of $title"
            this.title = title
            this.series = series
            authors = setOf("Author")
            if (percent != null) setLastPosition(Bookmark().apply { type = Bookmark.TYPE_LAST_POSITION; startPos = "/p.$percent"; this.percent = percent; timeStamp = 9 })
        }))
    }

    /** Through a file, as between two devices. */
    private fun make(): BackupContents = ByteArrayOutputStream().let { file ->
        BackupFile.write(file, await { backup.make() })
        BackupFile.read(ByteArrayInputStream(file.toByteArray()))
    }

    private fun restore(contents: BackupContents) = assertTrue(await { backup.restore(contents, mergeMode = true) })
    private fun icon(series: String) = await { library.awaitLoadSeriesIcons() }!![series]
    private fun choose(series: String, book: Long?, picture: ByteArray?, at: Long) = assertTrue(await { library.awaitSaveSeriesIcon(series, book, picture, at) })

    private val picture = byteArrayOf(1, 2, 3)

    @Test
    fun aNewDeviceGetsEverything() {
        add("One", "Numbers", 4200)
        add("Never opened")
        val id = book("One").id!!
        await { library.awaitSaveReadingSession(ReadingSession(bookId = id, startTime = 1000, duration = 500)) }
        place.settings.change(PropNames.App.NIGHT_MODE to "1", PropNames.App.SYNC_DIR to "here", PropNames.Engine.PROP_FONT_SIZE to "50")
        val file = make()
        assertEquals(listOf("One"), file.books.map { it.title })

        empty()
        place.settings.change(PropNames.App.SYNC_DIR to "there")
        restore(file)
        val book = book("One")
        assertEquals("/p.4200", book.lastPosition?.startPos)
        assertEquals("Numbers", book.series)
        assertEquals(500L, await { library.awaitGlobalReadingHistory() }.single { it.bookId == book.id }.duration)
        assertEquals("1", place.settings.getString(PropNames.App.NIGHT_MODE))
        assertEquals("50", place.settings.getString(PropNames.Engine.PROP_FONT_SIZE))
        assertEquals("there", place.settings.getString(PropNames.App.SYNC_DIR))

        // Once more changes nothing
        restore(file)
        assertEquals(1, books().size)
        assertEquals(1, await { library.awaitGlobalReadingHistory() }.count { it.bookId == book.id })
    }

    @Test
    fun iconsOfSeries() {
        for (series in listOf("Picture", "Cover", "Default", "None")) for (number in 1..2) add("$series $number", series)
        choose("Picture", null, picture, 100)
        choose("Cover", book("Cover 2").id, null, 200)
        choose("Default", null, null, 300)
        val file = make()
        assertEquals(setOf("Picture", "Cover", "Default"), file.seriesIcons.map { it.name }.toSet())

        // Another device knows the books, and has chosen something else before and after
        empty()
        for (series in listOf("Picture", "Cover", "Default", "None")) for (number in 1..2) add("$series $number", series)
        choose("Cover", null, picture, 199)
        choose("Default", null, picture, 301)
        choose("None", null, picture, 1)
        restore(file)
        assertArrayEquals(picture, await { library.awaitLoadSeriesPicture("Picture") })
        assertEquals(100L, icon("Picture")?.changed)
        assertEquals(book("Cover 2").id, icon("Cover")?.bookId)
        assertTrue("the later choice", icon("Default")!!.isPicture)
        assertTrue("the backup says nothing about it", icon("None")!!.isPicture)
        assertFalse(pendingFile.exists())
    }

    @Test
    fun anIconWaitsForItsBooks() {
        add("One", "Numbers")
        choose("Numbers", book("One").id, null, 100)
        val file = make()
        empty()
        restore(file)
        assertTrue(pendingFile.exists())
        // It is not forgotten in a backup that is made meanwhile
        assertEquals(listOf("Numbers"), make().seriesIcons.map { it.name })

        add("Two", "Numbers")
        await { backup.addPendingIcons() }
        assertNull("its book isn't here yet", icon("Numbers"))
        add("One", "Numbers")
        await { backup.addPendingIcons() }
        assertEquals(book("One").id, icon("Numbers")?.bookId)
        assertFalse(pendingFile.exists())
    }

    @Test
    fun aChoiceMadeWhileWaitingWins() {
        restore(BackupContents(emptyList(), seriesIcons = listOf(SeriesIconEntry("Numbers", 100, picture = Base64.encode(picture)))))
        add("One", "Numbers")
        choose("Numbers", null, null, 150)
        await { backup.addPendingIcons() }
        assertTrue(icon("Numbers")!!.isDefault)
        assertFalse(pendingFile.exists())
    }

    @Test
    fun aSeriesWithAnotherNameIsFoundByItsBooks() {
        for (title in listOf("One", "Two")) add(title, "Old name")
        choose("Old name", null, picture, 100)
        val file = make()
        await { library.awaitRenameSeries("Old name", "New name") }
        choose("New name", null, null, 50)
        restore(file)
        assertTrue(icon("New name")!!.isPicture)
    }

    @Test
    fun aFailedRestoreChangesNoSettings() {
        val file = BackupContents(listOf(BookInfo().apply { title = "no fingerprint" }), settings = BackupSettings(mapOf(PropNames.App.NIGHT_MODE to "1"), emptyMap()))
        assertFalse(await { backup.restore(file, mergeMode = true) })
        assertNull(place.settings.getString(PropNames.App.NIGHT_MODE))
    }
}
