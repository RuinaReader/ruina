/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.core

import android.content.Context
import androidx.annotation.WorkerThread
import java.io.File
import java.io.IOException

/** Copies of files that come with the app, for native code that can only read files. */
object AssetFiles {
    private val log = SRLog.create("assetfiles")

    /**
     * Copies all files of [assets] once after each update of the app.
     * @return where they are, also if some could not be copied.
     */
    @WorkerThread
    fun install(context: Context, assets: String, folderName: String): File {
        val folder = File(context.filesDir, folderName)
        try {
            folder.mkdirs()
            val updated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
            for (name in context.assets.list(assets).orEmpty()) {
                val file = File(folder, name)
                context.assets.open("$assets/$name").use { input ->
                    if (file.lastModified() < updated || file.length() != input.available().toLong()) {
                        file.outputStream().use { input.copyTo(it) }
                    }
                }
            }
        } catch (e: IOException) {
            log.error("can't copy '$assets' out of the app", e)
        }
        return folder
    }
}
