/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.playback

import android.content.Intent
import android.content.ContextWrapper
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.audio.AudioMediaIdCodec
import org.eu.nl.syu.yareader.audio.AudiobookProgress
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AudioPlaybackService : MediaSessionService() {
    private val log = SRLog.create("audioplayback")
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dbAccessor = DBServiceAccessor(ContextWrapper(this))
    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    private var progressJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        dbAccessor.bind()
        player = ExoPlayer.Builder(this).build().apply {
            repeatMode = Player.REPEAT_MODE_OFF
            playWhenReady = false
            addListener(playerListener)
        }
        session = MediaSession.Builder(this, player!!).build()
        startProgressTicker()
        log.info("AudioPlaybackService created")
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveProgress()
        stopSelf()
    }

    override fun onDestroy() {
        progressJob?.cancel()
        progressJob = null
        saveProgress()
        player?.removeListener(playerListener)
        session?.release()
        session = null
        player?.release()
        player = null
        dbAccessor.unbind()
        serviceScope.cancel()
        log.info("AudioPlaybackService destroyed")
        super.onDestroy()
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = serviceScope.launch {
            while (true) {
                delay(5000)
                if (player?.isPlaying == true) saveProgress()
            }
        }
    }

    private fun saveProgress() {
        val currentPlayer = player ?: return
        val mediaItem = currentPlayer.currentMediaItem ?: return
        val decoded = AudioMediaIdCodec.decode(mediaItem.mediaId) ?: return
        dbAccessor.runWithService(object : org.eu.nl.syu.yareader.db.DBServiceAccessor.Callback {
            override fun run(binder: org.eu.nl.syu.yareader.db.DBServiceBinder) {
                binder.saveAudiobookProgress(
                    AudiobookProgress(
                        audiobookId = decoded.first,
                        chapterIndex = decoded.second,
                        positionMs = currentPlayer.currentPosition
                    )
                )
            }
        })
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) saveProgress()
        }

        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            saveProgress()
        }
    }
}
