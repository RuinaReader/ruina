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

package org.eu.nl.syu.yareader.desktop.window

import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.IOException
import org.eu.nl.syu.yareader.core.SRLog

/** What a screen asks of the desktop around the program. Another one can be set for tests. */
interface DesktopActions {
    /** Opens a page in the browser. @return false if that didn't work */
    fun browse(url: String): Boolean
    fun copy(text: String): Boolean

    companion object {
        var current: DesktopActions = Real
    }

    private object Real : DesktopActions {
        private val log = SRLog.create("desktop")

        override fun browse(url: String): Boolean = try {
            ProcessBuilder("xdg-open", url).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
            true
        } catch (e: IOException) {
            log.error("cannot open '$url'", e)
            false
        }

        override fun copy(text: String): Boolean = try {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
            true
        } catch (e: IllegalStateException) {
            // Another program is using it
            log.error("cannot copy", e)
            false
        }
    }
}
