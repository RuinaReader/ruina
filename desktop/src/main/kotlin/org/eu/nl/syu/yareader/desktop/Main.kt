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

package org.eu.nl.syu.yareader.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.io.File
import java.io.IOException
import kotlin.system.exitProcess
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.LogOutput
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueue
import org.eu.nl.syu.yareader.desktop.engine.DesktopEngine
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.desktop.platform.ThreadTaskQueue
import org.eu.nl.syu.yareader.desktop.platform.XdgFolders
import org.eu.nl.syu.yareader.desktop.window.LibraryWindow
import org.eu.nl.syu.yareader.desktop.window.PortalPickers
import org.eu.nl.syu.yareader.desktop.window.WindowTaskQueue
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.eu.nl.syu.yareader.ui.platform.DesktopPickers

fun main(arguments: Array<String>) {
    if (arguments.firstOrNull() == LibraryCommand.NAME) {
        SRLog.output = LogOutput { _, _, _ -> }
        val program = start(ThreadTaskQueue("main queue"), emptyList()) ?: run {
            System.err.println("Ruina is running")
            exitProcess(1)
        }
        program.end(LibraryCommand(program, ::println).run(arguments.drop(1)))
    }
    val program = start(WindowTaskQueue(), arguments.map { File(it).absoluteFile }) ?: return
    try {
        runBlocking { BackgroundThread.await { DesktopEngine.setUp(program.files, program.folders) } }
    } catch (e: IOException) {
        System.err.println(e.message)
        program.end(1)
    }
    show(program)
    program.end()
}

/** @return null if the program runs already */
private fun start(main: TaskQueue, toOpen: List<File>): DesktopProgram? = try {
    DesktopProgram.start(ProgramFiles.find(), XdgFolders(System.getenv()), main, toOpen)
} catch (e: IOException) {
    System.err.println(e.message)
    exitProcess(1)
}

/** Returns when the window is closed. */
private fun show(program: DesktopProgram) {
    val library = LibraryWindow(program, checkNotNull(ReaderEngineObjectsAccessor.leaseEngineObjects().engine))
    program.imports.watch()
    // Java would end the program in its own way, see ProgramEnd
    application(exitProcessOnExit = false) {
        Window(
            onCloseRequest = ::exitApplication,
            state = rememberWindowState(size = DpSize(1000.dp, 760.dp)),
            title = "Ruina"
        ) {
            DesktopPickers.current = PortalPickers { window.windowHandle }
            library.Content()
        }
    }
}
