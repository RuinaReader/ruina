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

package org.eu.nl.syu.yareader.desktop.library

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.eu.nl.syu.yareader.backup.BackupContents
import org.eu.nl.syu.yareader.backup.BackupFile
import org.eu.nl.syu.yareader.backup.BackupFileNames
import org.eu.nl.syu.yareader.backup.ReadingInfoExportOptions
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.viewmodel.BackupFiles

/**
 * @param library the folder that the user has chosen for it
 * @param documents where backups go without one
 */
class DesktopBackupFiles(private val library: () -> File?, private val documents: File, private val onMessage: (String) -> Unit) : BackupFiles {
    // A drive that isn't there now must not become a folder with the same name
    private val folder: File get() = library()?.takeIf { it.isDirectory }?.let { File(it, BackupFileNames.BACKUP_DIR_NAME) } ?: documents

    override val defaultDestination: String get() = folder.path

    override fun nameOf(address: String) = address

    override fun write(contents: BackupContents, destination: String?, options: ReadingInfoExportOptions): String? {
        val file = destination?.let(::File) ?: File(folder, BackupFileNames.fileName(false, options.compressionEnabled))
        return file.path.takeIf { contents.writeTo(file, options) }
    }

    override fun open(address: String) = File(address).inputStream()

    override fun say(text: String, isLong: Boolean) = onMessage(text)
}

private val log = SRLog.create("backup")

/** A file that is there already stays as it is until the new one is complete. @return false if it could not be written */
internal fun BackupContents.writeTo(file: File, options: ReadingInfoExportOptions = ReadingInfoExportOptions()): Boolean {
    val part = File("${file.path}.part")
    return try {
        file.absoluteFile.parentFile.mkdirs()
        part.outputStream().use { BackupFile.write(it, this, options) }
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        true
    } catch (e: IOException) {
        log.error("cannot write the backup '$file'", e)
        part.delete()
        false
    }
}
