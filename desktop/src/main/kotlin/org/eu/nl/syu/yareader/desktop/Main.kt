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

import java.io.IOException
import kotlin.system.exitProcess
import org.eu.nl.syu.yareader.core.LogOutput
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.desktop.platform.ThreadTaskQueue
import org.eu.nl.syu.yareader.desktop.platform.XdgFolders

fun main(arguments: Array<String>) {
    if (arguments.firstOrNull() != LibraryCommand.NAME) {
        println("Ruina for the desktop is not finished yet.")
        return
    }
    SRLog.output = LogOutput { _, _, _ -> }
    val program = try {
        DesktopProgram.start(ProgramFiles.find(), XdgFolders(System.getenv()), ThreadTaskQueue("main queue"))
    } catch (e: IOException) {
        System.err.println(e.message)
        exitProcess(1)
    }
    if (program == null) {
        System.err.println("Ruina is running")
        exitProcess(1)
    }
    program.end(LibraryCommand(program, ::println).run(arguments.drop(1)))
}
