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

import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.system.exitProcess
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.LogOutput
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueue
import org.eu.nl.syu.yareader.desktop.engine.DesktopEngine
import org.eu.nl.syu.yareader.desktop.platform.JsonFileStore
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.desktop.platform.SpareMemory
import org.eu.nl.syu.yareader.desktop.platform.ThreadTaskQueue
import org.eu.nl.syu.yareader.desktop.platform.XdgFolders
import org.eu.nl.syu.yareader.desktop.window.LibraryWindow
import org.eu.nl.syu.yareader.desktop.window.MainWindow
import org.eu.nl.syu.yareader.desktop.window.WindowMemory
import org.eu.nl.syu.yareader.desktop.window.WindowTaskQueue
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor

fun main(arguments: Array<String>) {
    if (arguments.firstOrNull() == LibraryCommand.NAME) {
        SRLog.output = LogOutput { _, _, _ -> }
        val program = start(ThreadTaskQueue("main queue"), emptyList()) ?: run {
            System.err.println("Ruina is running")
            exitProcess(1)
        }
        program.end(LibraryCommand(program, ::println).run(arguments.drop(1)))
    }
    val toOpen = arguments.map { File(it).absoluteFile }
    val program = start(WindowTaskQueue(), toOpen) ?: return
    program.logBook.install()
    program.end.handleShutdown()
    val preferences = thread(name = "preferences") { program.preferences.start() }
    try {
        runBlocking { BackgroundThread.await { DesktopEngine.setUp(program.files, program.folders) } }
    } catch (e: IOException) {
        System.err.println(e.message)
        program.end(1)
    }
    // The window would be light for a moment. A desktop that doesn't answer isn't worth more
    preferences.join(1000)
    val library = LibraryWindow(program, checkNotNull(ReaderEngineObjectsAccessor.leaseEngineObjects().engine))
    // The window has given the settings their defaults
    program.logBook.apply(program.settings)
    library.begin(toOpen)
    program.imports.watch()
    SpareMemory().start()
    MainWindow(program, library, WindowMemory(JsonFileStore.open(File(program.folders.state, "window.json")))).show()
    program.end()
}

/** @return null if the program runs already */
private fun start(main: TaskQueue, toOpen: List<File>): DesktopProgram? = try {
    DesktopProgram.start(ProgramFiles.find(), XdgFolders(System.getenv()), main, toOpen)
} catch (e: IOException) {
    System.err.println(e.message)
    exitProcess(1)
}
