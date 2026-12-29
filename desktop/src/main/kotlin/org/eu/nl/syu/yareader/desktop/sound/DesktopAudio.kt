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
import org.eu.nl.syu.yareader.audio.AudioLibrary
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf

/**
 * Audiobooks and their player. Nothing is started before it is needed.
 *
 * @param folder of the library
 * @param covers a folder of its own
 */
class DesktopAudio(
    access: LibraryAccess, memory: KeyValueStore, folder: () -> File?, covers: File, turns: () -> SoundTurns, private val tell: (String) -> Unit
) {
    private val files = DesktopAudiobookFiles(folder, covers) { tell(textOf(Res.string.audio_needs_mpv)) }
    val library = AudioLibrary({ access }, memory, files)
    private val startedPlayer = lazy { DesktopAudioPlayer(library, files, turns, tell = tell) }

    /** To be made on the thread of the window. */
    val player: DesktopAudioPlayer by startedPlayer

    /** Returns when the place in the book is saved. */
    suspend fun close() {
        if (startedPlayer.isInitialized()) player.close()
    }
}
