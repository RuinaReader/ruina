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

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.eu.nl.syu.yareader.audio.AudioOutput
import org.eu.nl.syu.yareader.audio.AudioProblem
import org.eu.nl.syu.yareader.audio.AudioSource
import org.eu.nl.syu.yareader.audio.AudioState
import org.eu.nl.syu.yareader.audio.AudioStatus
import org.eu.nl.syu.yareader.audio.isChapterComplete
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.cbrt
import kotlin.math.roundToLong

/**
 * Plays audiobooks with libmpv. All its calls happen on one thread of its own, which starts with the first file; the
 * functions here only leave a task for it. They can be called from any thread.
 */
class MpvOutput internal constructor(
    private val load: () -> LibMpv?,
    private val options: List<Pair<String, String>>,
) : AudioOutput {
    constructor() : this({ LibMpv.load() }, System.getProperty("ruina.audio.output")?.let { listOf("ao" to it) } ?: DEVICE_OPTIONS)

    private val _state = MutableStateFlow(AudioState())
    override val state: StateFlow<AudioState> = _state.asStateFlow()

    // Guarded by lock, as is every change of the state: it is changed by the callers and by the player's thread
    private val lock = Any()
    private var opened = 0
    private var seeksWaiting = 0
    private var volume = 1f
    private var player: MpvPlayer? = null
    private var thread: Thread? = null
    private var isClosed = false

    private val tasks = ConcurrentLinkedQueue<(MpvPlayer) -> Unit>()

    // Only for the player's thread
    private var loadedNumber = 0
    private var entry = 0L
    private var isCurrent = false
    private var isLoaded = false

    /** Until it has got there libmpv may still tell the old place. */
    private var isSeeking = false

    override fun open(source: AudioSource, positionMillis: Long, speed: Float, playNow: Boolean): Unit = synchronized(lock) {
        if (isClosed) return
        val number = ++opened
        val state = AudioState(
            AudioStatus.LOADING, source, positionMillis.coerceAtLeast(0), speed = allowed(speed), isPlayWanted = playNow
        )
        val problem = source.problem()
        if (problem != null) {
            _state.value = state.failed(problem)
            post { it.command("stop") }
            return
        }
        _state.value = state
        post(startIfNeeded = true) { player -> if (synchronized(lock) { number == opened }) load(player, number) }
    }

    override fun play(): Unit = synchronized(lock) {
        val now = _state.value
        val source = now.source ?: return
        when (now.status) {
            AudioStatus.EMPTY -> Unit
            AudioStatus.ENDED -> open(source, 0, now.speed, playNow = true)
            AudioStatus.FAILED -> open(source, now.positionMillis, now.speed, playNow = true)
            else -> setPlaying(true)
        }
    }

    override fun pause(): Unit = synchronized(lock) { setPlaying(false) }

    private fun setPlaying(isWanted: Boolean) {
        val now = _state.value
        val status = when (now.status) {
            AudioStatus.PLAYING, AudioStatus.PAUSED -> if (isWanted) AudioStatus.PLAYING else AudioStatus.PAUSED
            AudioStatus.LOADING -> AudioStatus.LOADING
            else -> return
        }
        _state.value = now.copy(status = status, isPlayWanted = isWanted)
        // Until it is loaded it has to stay paused, or the beginning would be heard before the place is found
        post { if (isLoaded) it.set("pause", !synchronized(lock) { _state.value.isPlayWanted }) }
    }

    override fun seekTo(millis: Long): Unit = synchronized(lock) {
        val now = _state.value
        val source = now.source ?: return
        val target = millis.coerceAtLeast(0)
        when (now.status) {
            AudioStatus.PLAYING, AudioStatus.PAUSED -> {
                _state.value = now.copy(positionMillis = target)
                seeksWaiting++
                post {
                    synchronized(lock) { seeksWaiting-- }
                    if (isLoaded) seek(it, target)
                }
            }
            AudioStatus.LOADING, AudioStatus.FAILED -> _state.value = now.copy(positionMillis = target)
            AudioStatus.ENDED -> open(source, target, now.speed, playNow = false)
            AudioStatus.EMPTY -> Unit
        }
    }

    override fun setSpeed(speed: Float): Unit = synchronized(lock) {
        val value = allowed(speed)
        _state.value = _state.value.copy(speed = value)
        post { it.set("speed", value.toDouble()) }
    }

    override fun setVolume(volume: Float): Unit = synchronized(lock) {
        this.volume = volume.coerceIn(0f, 1f)
        post { applyVolume(it) }
    }

    override fun stop(): Unit = synchronized(lock) {
        opened++
        _state.value = AudioState(speed = _state.value.speed)
        post { it.command("stop") }
    }

    override fun close() {
        val running = synchronized(lock) {
            isClosed = true
            opened++
            _state.value = AudioState(speed = _state.value.speed)
            player?.wakeUp()
            thread
        }
        // A sound device that doesn't answer must not keep the app from ending
        if (running != Thread.currentThread()) running?.join(2_000)
    }

    /** In the order of the calls. Without a player there is nothing to do, except for the one that starts it. */
    private fun post(startIfNeeded: Boolean = false, task: (MpvPlayer) -> Unit) {
        if (isClosed || thread == null && !startIfNeeded) return
        tasks += task
        if (thread == null) {
            thread = Thread(::run, "audio player").apply {
                isDaemon = true
                start()
            }
        } else {
            player?.wakeUp()
        }
    }

    private fun run() {
        val created = try {
            load()?.open(options)
        } catch (_: Throwable) {
            // A libmpv that lacks a function, or can't be called at all
            null
        }
        if (created == null) {
            synchronized(lock) {
                tasks.clear()
                thread = null
                if (_state.value.status == AudioStatus.LOADING) _state.value = _state.value.failed(AudioProblem.NO_PLAYER)
            }
            return
        }
        synchronized(lock) { player = created }
        for (name in listOf("time-pos", "duration")) created.observe(name)
        try {
            while (!synchronized(lock) { isClosed }) {
                while (true) (tasks.poll() ?: break)(created)
                val event = created.waitEvent(60.0)
                if (event is MpvEvent.Shutdown) break
                handle(created, event)
            }
        } finally {
            synchronized(lock) {
                player = null
                thread = null
                tasks.clear()
                change { it.failed(AudioProblem.OTHER) }
            }
            created.destroy()
        }
    }

    private fun load(player: MpvPlayer, number: Int) {
        loadedNumber = number
        isCurrent = false
        isLoaded = false
        player.set("pause", true)
        player.set("speed", state.value.speed.toDouble())
        applyVolume(player)
        val location = state.value.source?.location ?: return
        if (player.command("loadfile", location) < 0) {
            change { it.failed(AudioProblem.OTHER) }
            return
        }
        // Events of the file before may still be waiting. The list has only the new one now
        entry = player.long("playlist/0/id") ?: ANY_ENTRY
    }

    /** People hear and libmpv counts differently: its volume is cubic, the one of the app linear as on Android. */
    private fun applyVolume(player: MpvPlayer) {
        player.set("volume", 100.0 * cbrt(synchronized(lock) { volume }.toDouble()))
    }

    private fun handle(player: MpvPlayer, event: MpvEvent) {
        when (event) {
            is MpvEvent.Started -> isCurrent = entry == ANY_ENTRY || event.entry == entry
            is MpvEvent.Loaded -> if (isCurrent) begin(player)
            is MpvEvent.Changed -> if (isLoaded && event.value != null) take(event.name, event.value)
            is MpvEvent.Ended -> if (event.reason != MpvEvent.Ended.STOPPED && (entry == ANY_ENTRY || event.entry == entry)) {
                isLoaded = false
                change {
                    if (event.reason == MpvEvent.Ended.END_OF_FILE) it.ended() else it.failed(audioProblemOf(event))
                }
            }
            is MpvEvent.Ready -> isSeeking = false
            else -> Unit
        }
    }

    private fun begin(player: MpvPlayer) {
        isLoaded = true
        val duration = player.double("duration")?.toMillis()
        var start = 0L
        change {
            start = it.positionMillis
            it.copy(durationMillis = duration)
        }
        isSeeking = false
        if (start > 0) seek(player, start)
        change {
            player.set("pause", !it.isPlayWanted)
            it.copy(status = if (it.isPlayWanted) AudioStatus.PLAYING else AudioStatus.PAUSED)
        }
    }

    private fun seek(player: MpvPlayer, millis: Long) {
        isSeeking = player.set("time-pos", millis / 1000.0) >= 0
    }

    private fun take(name: String, value: Double) = change {
        when {
            name == "duration" -> it.copy(durationMillis = value.toMillis())
            seeksWaiting == 0 && !isSeeking -> it.copy(positionMillis = value.toMillis().coerceAtLeast(0))
            else -> it
        }
    }

    /** Only for the player's thread: news of a file that has been replaced meanwhile must not change the state of the new one. */
    private fun change(change: (AudioState) -> AudioState) = synchronized(lock) {
        val now = _state.value
        val isActive = now.status == AudioStatus.LOADING || now.status == AudioStatus.PLAYING || now.status == AudioStatus.PAUSED
        if (isActive && !isClosed && loadedNumber == opened) _state.value = change(now)
    }

    private fun AudioState.ended() = copy(
        status = AudioStatus.ENDED, isPlayWanted = false, isComplete = isChapterComplete(positionMillis, durationMillis)
    )

    private fun AudioState.failed(problem: AudioProblem) = copy(status = AudioStatus.FAILED, isPlayWanted = false, problem = problem)

    private fun allowed(speed: Float) = if (speed.isNaN()) 1f else speed.coerceIn(.25f, 4f)

    private fun Double.toMillis() = (this * 1000).roundToLong()

    private companion object {
        const val ANY_ENTRY = -1L

        /**
         * Without the list libmpv would also try to start a JACK server. Versions before 0.35 don't know PipeWire and refuse
         * the first one; the second is for them. Never `audio-fallback-to-null`: it "plays" when there is no device.
         */
        // For tests, the system property ruina.audio.output names another one, such as "null"
        val DEVICE_OPTIONS = listOf(
            "ao" to "pulse,alsa",
            "ao" to "pipewire,pulse,alsa",
            "audio-client-name" to "Ruina",
        )
    }
}
