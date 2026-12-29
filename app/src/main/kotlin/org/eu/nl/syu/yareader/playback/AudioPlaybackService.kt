/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.MainActivity
import org.eu.nl.syu.yareader.audio.AudioLibrary
import org.eu.nl.syu.yareader.audio.AudioMediaIdCodec
import org.eu.nl.syu.yareader.audio.AudiobookProgress
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf

/** Plays audiobooks, also while the app is not on the screen, and remembers the place. */
class AudioPlaybackService : MediaSessionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var session: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val voice = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build()
        val built = ExoPlayer.Builder(this)
            // Makes room for calls and other sounds, and doesn't go on aloud when the headphones are pulled out
            .setAudioAttributes(voice, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(BACK)
            .setSeekForwardIncrementMs(FORWARD)
            .build()
        built.addListener(listener)
        player = built
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, built)
            .setSessionActivity(openApp)
            .setMediaButtonPreferences(
                listOf(
                    CommandButton.Builder(CommandButton.ICON_SKIP_BACK_10).setPlayerCommand(Player.COMMAND_SEEK_BACK)
                        .setDisplayName(textOf(Res.string.audio_back)).build(),
                    CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_30).setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
                        .setDisplayName(textOf(Res.string.audio_forward)).build()
                )
            )
            .build()
        scope.launch {
            while (true) {
                delay(5000)
                if (player?.isPlaying == true) saveProgress()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveProgress()
        // Whoever closes the app while a book is read to them wants to hear on
        if (player?.isPlaying != true) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        saveProgress()
        session?.release()
        session = null
        player?.removeListener(listener)
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun saveProgress() {
        val current = player ?: return
        val (book, chapter) = AudioMediaIdCodec.decode(current.currentMediaItem?.mediaId) ?: return
        AudioLibrary.saveProgress(this, AudiobookProgress(book, chapter, current.currentPosition.coerceAtLeast(0L)))
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) saveProgress()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Not when a book is only put into the player
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) saveProgress()
        }
    }

    companion object {
        const val BACK = 10_000L
        const val FORWARD = 30_000L
    }
}
