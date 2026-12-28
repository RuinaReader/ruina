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

package org.eu.nl.syu.yareader.image

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import org.eu.nl.syu.yareader.core.AssetFiles
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.engine.EngineFolders
import org.eu.nl.syu.yareader.engine.PixelAllocator
import org.eu.nl.syu.yareader.engine.PixelTarget

/** The engine draws straight into the [bitmap], nothing is copied. */
class BitmapTarget(val bitmap: Bitmap) : PixelTarget {
    override val width get() = bitmap.width
    override val height get() = bitmap.height
    override val platformObject get() = bitmap
}

val PixelTarget.bitmap: Bitmap
    get() = platformObject as Bitmap

/** Makes the bitmaps for pictures whose size only the engine knows. */
class BitmapAllocator(private val config: Bitmap.Config = Bitmap.Config.ARGB_8888) : PixelAllocator {

    override fun allocate(width: Int, height: Int): PixelTarget? = try {
        BitmapTarget(Bitmap.createBitmap(width, height, config))
    } catch (e: OutOfMemoryError) {
        log.error("no memory for a picture of $width × $height", e)
        null
    } catch (e: IllegalArgumentException) {
        log.error("a picture can't have $width × $height", e)
        null
    }

    private companion object {
        val log = SRLog.create("bitmaps")
    }
}

fun engineFolders(context: Context) = EngineFolders(context.filesDir, context.cacheDir) {
    AssetFiles.install(context, "pdf-fonts", "pdf-fonts")
}
