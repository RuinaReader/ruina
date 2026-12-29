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
package org.eu.nl.syu.yareader.ui

import android.content.Context
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.db.DBOpenHelper
import org.eu.nl.syu.yareader.engine.TestEngine
import org.eu.nl.syu.yareader.library.ImportObserver
import org.eu.nl.syu.yareader.library.LibraryProcessingAccessor
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.testfolder.TestFolder
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Not a test: it fills the test app with a small library, for a look at the screens by hand.
 * `am instrument -w -e look yes -e class org.eu.nl.syu.yareader.ui.PrepareLook …`, then open the test app.
 */
@RunWith(AndroidJUnit4::class)
class PrepareLook {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun fb2(title: String, author: String, series: String? = null, number: Int = 0) = """<?xml version="1.0" encoding="utf-8"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info><genre>sf</genre>
<author><first-name>${author.substringBefore(' ')}</first-name><last-name>${author.substringAfter(' ')}</last-name></author>
<book-title>$title</book-title><annotation><p>What $title is about.</p></annotation><lang>en</lang>${series?.let { "<sequence name=\"$it\" number=\"$number\"/>" }.orEmpty()}
</title-info></description><body>${(1..12).joinToString("") { chapter ->
        "<section><title><p>Chapter $chapter</p></title>" + (1..20).joinToString("") { "<p>${"The rain had not stopped since the morning, and nobody in the house spoke of it. ".repeat(5)}</p>" } + "</section>"
    }}</body></FictionBook>""".toByteArray()

    @Test
    fun library() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("look") == "yes")
        val folder = TestFolder(context)
        context.deleteDatabase(DBOpenHelper.DATABASE_NAME)
        folder.make()
        folder.forget() // The app loses the permission when it is started anew, so the books are copied
        folder.write("test.epub", TestEngine.asset("books/test.epub"))
        folder.write("test.fb2", TestEngine.asset("books/test.fb2"))
        folder.write("A Quiet House.fb2", fb2("A Quiet House", "Mara Lind"))
        for ((i, title) in listOf("The Lower Gate", "The Long Stair", "The Lamp Room").withIndex())
            folder.write("tower/$title.fb2", fb2(title, "Ivo Brandt", "The Tower", i + 1))
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit(commit = true) {
            putString(PropNames.App.ONBOARDING_COMPLETE, "1")
        }
        TestEngine.engine
        val service = LibraryProcessingAccessor(context)
        val done = CountDownLatch(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            service.runWithService(object : LibraryProcessingAccessor.Callback {
                override fun run(binder: LibraryProcessingBinder) {
                    binder.registerProgressCallback(object : ImportObserver {
                        override fun onDone() = done.countDown()
                    }, TaskQueues.main)
                    binder.copyFolder(folder.tree)
                }
            })
        }
        assertTrue(done.await(40, TimeUnit.SECONDS))
        service.unbind()
    }
}
