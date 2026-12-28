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

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** The setting "Speech service". It belongs to this device only. */
enum class SpeechService {
    /** The system's, and the app's own as soon as the system's loses the end of a sentence. */
    AUTOMATIC,
    SYSTEM,
    OWN,
}

/** What the user can do about a speech service that isn't in order. To be shown once. */
enum class SpeechAdvice {
    /**
     * Reading goes on, but with small gaps: the system's service loses the ends of sentences, and an own one isn't possible.
     * It helps to install PipeWire and set `AudioOutputMethod "pipewire"` in the configuration of speech-dispatcher.
     */
    USE_PIPEWIRE,
}

/** How the app's own service did with a [version] of speech-dispatcher. After an update everything is tried again. */
data class SpeechExperience(val version: String, val isOwnBetter: Boolean)

interface SpeechMemory {
    var experience: SpeechExperience?
}

/** Two lines in a file. If it can't be read or written, the next start just learns it again. */
class SpeechMemoryFile(private val file: Path) : SpeechMemory {
    override var experience: SpeechExperience?
        get() = try {
            val lines = Files.readAllLines(file)
            when (lines.getOrNull(1)) {
                "own" -> SpeechExperience(lines[0], isOwnBetter = true)
                "system" -> SpeechExperience(lines[0], isOwnBetter = false)
                else -> null
            }
        } catch (_: IOException) {
            null
        }
        set(value) {
            try {
                if (value == null) {
                    Files.deleteIfExists(file)
                    return
                }
                Files.createDirectories(file.toAbsolutePath().parent)
                val next = file.resolveSibling("${file.fileName}.new")
                Files.writeString(next, "${value.version}\n${if (value.isOwnBetter) "own" else "system"}\n")
                Files.move(next, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: IOException) {
            }
        }
}
