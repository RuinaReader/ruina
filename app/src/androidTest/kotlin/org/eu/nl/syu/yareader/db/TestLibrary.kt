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

package org.eu.nl.syu.yareader.db

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import kotlin.random.Random

/** The database of the test app. */
object TestLibrary {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    val platform: LibraryPlatform = AndroidLibraryPlatform

    fun open(schema: SqlSchema = LibrarySchema): SqlDatabase = DBOpenHelper(context, schema = schema).open()

    fun delete() {
        context.deleteDatabase(DBOpenHelper.DATABASE_NAME)
    }

    /** A PNG that is much bigger than the same picture as a JPEG. */
    fun picture(width: Int, height: Int): ByteArray {
        val random = Random(1)
        val pixels = IntArray(width * height) { 0xFF404040.toInt() + (random.nextInt() and 0x070707) }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
