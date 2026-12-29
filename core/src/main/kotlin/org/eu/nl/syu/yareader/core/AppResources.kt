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

package org.eu.nl.syu.yareader.core

import java.io.IOException
import java.io.InputStream

/** The files that come with the app and are the same on every platform, such as `css/fb2.css`. */
fun interface AppResources {

    @Throws(IOException::class)
    fun open(name: String): InputStream

    /** Null if it can't be read. That is a fault of the app, so it is logged. */
    fun read(name: String): ByteArray? = try {
        open(name).use { it.readBytes() }
    } catch (e: IOException) {
        log.error("can't read '$name' of the app", e)
        null
    }

    private companion object {
        val log = SRLog.create("resources")
    }
}
