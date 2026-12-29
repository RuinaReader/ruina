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

package org.eu.nl.syu.yareader.library

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.eu.nl.syu.yareader.db.DBOpenHelper
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.engine.TestEngine
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.PreferencesStore
import org.eu.nl.syu.yareader.testfolder.TestFolder

/** Where the import of a test finds and puts everything: a folder with books, the database, the app's own copies. */
class ImportPlace {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val ownFolder = context.getDir("books", Context.MODE_PRIVATE)

    val folder = TestFolder(context)
    val settings: KeyValueStore = PreferencesStore(context, "import-test-settings")
    val sources = DecryptedSources(PreferencesStore(context, "import-test-sources"))
    val temporary = File(context.cacheDir, "import-test")
    val database: DBServiceAccessor
    val storage: BookStorage

    init {
        TestEngine.engine
        empty()
        folder.make()
        context.deleteDatabase(DBOpenHelper.DATABASE_NAME)
        database = DBServiceAccessor(context as? ContextWrapper ?: ContextWrapper(context))
        storage = context.bookStorageIn(folder.tree)
    }

    /** All files in the app's own folder, also unfinished ones. */
    fun ownFiles(): List<File> = ownFolder.walk().filter { it.isFile }.toList()

    private fun empty() {
        settings.change(settings.all.mapValues { null })
        context.getSharedPreferences("import-test-sources", Context.MODE_PRIVATE).edit().clear().commit()
        temporary.deleteRecursively()
        ownFiles().forEach { it.delete() }
    }

    fun close() {
        database.unbind()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        empty()
        folder.make()
        folder.forget()
    }
}
