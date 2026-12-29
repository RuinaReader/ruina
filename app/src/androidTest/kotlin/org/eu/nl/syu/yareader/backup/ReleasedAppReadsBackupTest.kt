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
import java.util.zip.GZIPInputStream
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.settings.PropNames
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Reads a new file in the way the released apps do, which only know version 3. */
class ReleasedAppReadsBackupTest {

    /** From ReadingInfoBackup.parse() of version 3. */
    private fun parse(file: ByteArray): JSONObject {
        assertEquals("YRBK", String(file, 0, 4))
        assertEquals("gzip", 1, file[11].toInt())
        return JSONObject(GZIPInputStream(ByteArrayInputStream(file, 12, file.size - 12)).use { it.readBytes() }.toString(Charsets.UTF_8).trim())
    }

    @Test
    fun everythingIsWhereItWas() {
        val book = BookInfo().apply {
            fileInfo.fingerprint = "abc"
            fileInfo.fileName = "b.fb2"
            title = "T"
            authors = linkedSetOf("One", "Two")
            seriesNumber = 3
            readingStatus = BookInfo.ReadingStatus.DONE
            setBookmarks(listOf(Bookmark().apply { type = Bookmark.TYPE_LAST_POSITION; startPos = "/x"; percent = 77; readingTime = 5_000_000_000 }))
        }
        val settings = BackupSettings(
            mapOf(PropNames.App.NIGHT_MODE to "1", PropNames.Engine.PROP_FONT_SIZE to "40", "a.set" to setOf("x", "y")),
            mapOf(PropNames.Engine.PROP_FONT_SIZE to 13.3f)
        )
        val contents = BackupContents(listOf(book), listOf(ReadingHistoryEntry("abc", 7, 8)), settings, listOf(SeriesIconEntry("S", 1, picture = "AAEC")))
        val root = parse(ByteArrayOutputStream().also { BackupFile.write(it, contents) }.toByteArray())

        val json = root.optJSONArray("books")!!.getJSONObject(0)
        assertEquals("abc", json.optString("fingerprint"))
        assertEquals("T", json.optString("title"))
        assertEquals("Two", json.optJSONArray("authors")!!.optString(1))
        assertEquals(3, json.optInt("seriesNumber"))
        assertEquals(BookInfo.ReadingStatus.DONE.ordinal, json.optInt("status", 0))
        assertEquals("not the word null", "", json.optString("description"))
        assertFalse(json.has("series"))
        val mark = json.optJSONArray("bookmarks")!!.getJSONObject(0)
        assertEquals(77, mark.optInt("percent"))
        assertEquals("/x", mark.optString("startPos"))
        assertEquals(5_000_000_000, mark.optLong("readingTime"))
        assertEquals(8L, root.optJSONArray("sessions")!!.getJSONObject(0).optLong("duration"))
        val values = root.optJSONObject("settings")!!
        assertEquals("1", values.get(PropNames.App.NIGHT_MODE))
        assertEquals("40", values.get(PropNames.Engine.PROP_FONT_SIZE))
        assertEquals(2, values.getJSONArray("a.set").length())
    }
}
