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

import org.eu.nl.syu.yareader.audio.AudioProblem
import org.eu.nl.syu.yareader.audio.AudioSource
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path

/**
 * What stands against giving [this] to libmpv, or null. Only whole paths of files may reach it: it would take a folder for
 * a playlist, and an address on the internet for something to open.
 */
internal fun AudioSource.problem(): AudioProblem? {
    val path = try {
        Path.of(location)
    } catch (_: InvalidPathException) {
        return AudioProblem.FILE_MISSING
    }
    return when {
        !path.isAbsolute || !Files.exists(path) -> AudioProblem.FILE_MISSING
        !Files.isRegularFile(path) -> AudioProblem.NOT_AUDIO
        !Files.isReadable(path) -> AudioProblem.NO_ACCESS
        else -> null
    }
}

internal fun audioProblemOf(event: MpvEvent.Ended): AudioProblem = when {
    event.error == MpvPlayer.ERROR_NO_DEVICE -> AudioProblem.NO_DEVICE
    event.error == MpvPlayer.ERROR_NOTHING_TO_PLAY || event.error == MpvPlayer.ERROR_UNKNOWN_FORMAT -> AudioProblem.NOT_AUDIO
    // Taken for a playlist
    event.reason == 5 -> AudioProblem.NOT_AUDIO
    else -> AudioProblem.OTHER
}
