/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.library

import org.eu.nl.syu.yareader.models.DocumentFormat
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncFolderRulesTest {

    @Test
    fun scansTheUsersOwnFoldersAtAnyDepth() {
        assertTrue(SyncFolderRules.shouldScanFolder("files", isTopLevel = true))
        assertTrue(SyncFolderRules.shouldScanFolder("Fantasy", isTopLevel = true))
        assertTrue(SyncFolderRules.shouldScanFolder("Aeron Dusk", isTopLevel = false))
    }

    @Test
    fun skipsTheFoldersTheAppCreatesForItself() {
        for (name in listOf("removed", "backup", "autobackup", "images", "audio", "logs"))
            assertFalse(name, SyncFolderRules.shouldScanFolder(name, isTopLevel = true))
    }

    @Test
    fun appFolderNamesAreOnlySpecialAtTheTop() {
        assertTrue(SyncFolderRules.shouldScanFolder("removed", isTopLevel = false))
    }

    @Test
    fun skipsHiddenFoldersAndFiles() {
        assertFalse(SyncFolderRules.shouldScanFolder(".trash", isTopLevel = false))
        assertFalse(SyncFolderRules.isBook("._Dune.epub"))
    }

    @Test
    fun recognizesBooksByExtension() {
        assertTrue(SyncFolderRules.isBook("Dune.epub"))
        assertTrue(SyncFolderRules.isBook("DUNE.EPUB"))
        assertTrue(SyncFolderRules.isBook("Ender's Game.fb2.zip"))
        assertTrue(SyncFolderRules.isBook("manual.pdf"))
    }

    @Test
    fun rejectsDamagedBooksOpenedAsPlainText() {
        assertFalse(SyncFolderRules.isExpectedFormat("Broken.epub", DocumentFormat.TXT))
        assertTrue(SyncFolderRules.isExpectedFormat("Dune.epub", DocumentFormat.EPUB))
        assertTrue(SyncFolderRules.isExpectedFormat("notes.txt", DocumentFormat.TXT))
    }

    @Test
    fun ignoresFilesThatAreNotBooks() {
        assertFalse(SyncFolderRules.isBook("cover.jpg"))
        assertFalse(SyncFolderRules.isBook("chapter 9.mp3"))
        assertFalse(SyncFolderRules.isBook("Readme.txt"))
        assertFalse(SyncFolderRules.isBook("no extension"))
    }
}
