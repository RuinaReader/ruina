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
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import org.eu.nl.syu.yareader.core.SRLog

/** What a screen asks of the desktop around the program. Another one can be set for tests. */
interface DesktopActions {
    /** Opens a page in the browser. @return false if that didn't work */
    fun browse(url: String): Boolean
    fun copy(text: String): Boolean
    fun copyPicture(png: ByteArray): Boolean

    /**
     * Starts a program as it is, without a shell.
     *
     * @param onFailed if it can't be started, or gives up at once. On any thread
     */
    fun run(command: List<String>, onFailed: () -> Unit)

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

        override fun run(command: List<String>, onFailed: () -> Unit) {
            try {
                val process = ProcessBuilder(command).directory(File(System.getProperty("user.home"))).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
                process.outputStream.close()
                // Later, nobody would know any more what the message is about
                process.onExit().completeOnTimeout(null, 5, TimeUnit.SECONDS).thenAccept { ended ->
                    if (ended != null && ended.exitValue() != 0) {
                        log.warn("'${command.first()}' ended with ${ended.exitValue()}")
                        onFailed()
                    }
                }
            } catch (e: IOException) {
                log.error("cannot start '${command.first()}'", e)
                onFailed()
            }
        }

        override fun copy(text: String) = copy(StringSelection(text))

        override fun copyPicture(png: ByteArray): Boolean {
            val picture = ImageIO.read(png.inputStream()) ?: return false
            return copy(object : Transferable {
                override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)
                override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.imageFlavor
                override fun getTransferData(flavor: DataFlavor): Any = if (isDataFlavorSupported(flavor)) picture else throw UnsupportedFlavorException(flavor)
            })
        }

        private fun copy(content: Transferable): Boolean = try {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(content, null)
            true
        } catch (e: IllegalStateException) {
            // Another program is using it
            log.error("cannot copy", e)
            false
        }
    }
}
