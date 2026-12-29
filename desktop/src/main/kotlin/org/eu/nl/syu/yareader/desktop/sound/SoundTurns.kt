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

import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.playback.MediaCommand
import org.eu.nl.syu.yareader.playback.MediaControls
import org.eu.nl.syu.yareader.playback.NowPlaying

/** Only one part of the program is heard at a time, and the media keys belong to that one. For the main thread. */
class SoundTurns(private val controls: MediaControls, showApp: () -> Unit) : AutoCloseable {
    interface Player {
        fun pause()
        fun onCommand(command: MediaCommand)
    }

    private var current: Player? = null

    init {
        controls.onCommand { command ->
            TaskQueues.main.post { if (command == MediaCommand.ShowApp) showApp() else current?.onCommand(command) }
        }
    }

    /** What [player] plays now. If it is heard, others become silent. */
    fun show(player: Player, item: NowPlaying) {
        val last = current
        if (last !== player) {
            if (last != null && !item.isPlaying) return
            // Before it pauses, because then it tells so here
            current = player
            last?.pause()
        }
        controls.show(item)
    }

    /** [player] has nothing to play any more. */
    fun leave(player: Player) {
        if (current !== player) return
        current = null
        controls.show(null)
    }

    /** Can be called from any thread. */
    override fun close() = controls.close()
}
