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

package org.eu.nl.syu.yareader.desktop.sound

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import org.eu.nl.syu.yareader.audio.AudioFileTags
import org.eu.nl.syu.yareader.audio.AudioProblem
import org.eu.nl.syu.yareader.audio.AudioSource
import org.eu.nl.syu.yareader.audio.AudioTags
import org.eu.nl.syu.yareader.audio.AudioTagsResult
import org.eu.nl.syu.yareader.audio.AudioTrackMetadata
import org.eu.nl.syu.yareader.audio.AudiobookFiles
import org.eu.nl.syu.yareader.audio.AudiobookScanner
import org.eu.nl.syu.yareader.audio.audioTrackMetadata
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.library.FolderAccess
import org.eu.nl.syu.yareader.library.FolderEntry
import org.eu.nl.syu.yareader.library.PlainFolder

/**
 * The "audio" folder in the folder of the library. Books and chapters are known by their paths below it, so they stay the
 * same when the library is moved.
 *
 * @param covers for the pictures from inside of files. They are made again if they are gone.
 * @param onNoPlayer when books were found that can't be played
 */
class DesktopAudiobookFiles(
    private val folder: () -> File?, private val covers: File, private val tags: AudioTags = MpvTags(), private val onNoPlayer: () -> Unit
) : AudiobookFiles {
    override fun library(): FolderAccess? = folder()?.let(::PlainFolder)

    override val canReadTags get() = LibMpv.load() != null

    override fun read(file: FolderEntry): AudioTrackMetadata {
        val address = file.path.removePrefix("${AudiobookScanner.FOLDER}/")
        val found: AudioFileTags? = when (val result = tags.read(AudioSource(fileOf(address)?.path.orEmpty()))) {
            is AudioTagsResult.Found -> result.tags
            is AudioTagsResult.Failed -> {
                if (result.problem != AudioProblem.NO_PLAYER) log.error("can't read the tags of '$address': ${result.problem}")
                null
            }
        }
        return audioTrackMetadata(found, file.name, if (found?.hasCover == true) INSIDE + address else null)
    }

    override fun onSearched(count: Int) {
        tags.close()
        if (count > 0 && !canReadTags) onNoPlayer()
    }

    /** @return null without a library */
    fun fileOf(address: String): File? = folder()?.absoluteFile?.let { File(it, "${AudiobookScanner.FOLDER}/$address") }

    override fun openCover(address: String): InputStream? = coverFile(address)?.inputStream()

    /** @return null if there is none. Takes a while. */
    fun coverFile(address: String): File? {
        val source = fileOf(address.removePrefix(INSIDE)) ?: return null
        if (!address.startsWith(INSIDE)) return source.takeIf { it.isFile }
        val name = MessageDigest.getInstance("SHA-256").digest("$source:${source.lastModified()}:${source.length()}".toByteArray()).toHexString()
        val file = File(covers, "$name.png")
        if (file.isFile) return file
        val picture = tags.cover(AudioSource(source.path)) ?: return null
        return try {
            covers.mkdirs()
            // Another thread may be looking for the same one
            val part = File.createTempFile("cover", null, covers)
            part.writeBytes(picture)
            if (part.renameTo(file)) file else null
        } catch (e: IOException) {
            log.error("can't keep a cover", e)
            null
        }
    }

    private companion object {
        val log = SRLog.create("audiofiles")

        /** Before the path of the file that has the picture in it. No path below the folder begins like this. */
        const val INSIDE = "/inside/"
    }
}
