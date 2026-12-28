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
import org.eu.nl.syu.yareader.playback.MediaCommand
import org.eu.nl.syu.yareader.playback.MediaControls
import org.eu.nl.syu.yareader.playback.NowPlaying
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.exceptions.DBusException
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.types.Variant
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import kotlin.math.abs

enum class MediaControlsStatus {
    /** Nothing has been shown yet, or it was taken away again. */
    IDLE,
    READY,

    /** There is no D-Bus. Everything else works, only without media keys. */
    UNAVAILABLE,
}

/**
 * Media keys and the player of the desktop, through MPRIS on the session's D-Bus. The app is registered only while there is
 * something to show, so that the keys go to other players otherwise.
 *
 * @param bus the address of the bus, or null if there is none.
 * @param desktopEntry the name of the app's `.desktop` file without its ending, for the icon.
 */
class MprisControls(private val bus: String? = sessionBus(), private val desktopEntry: String = "ruina") : MediaControls {
    // Connecting can take a while, and the order has to stay
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "media controls").apply { isDaemon = true } }

    @Volatile
    private var listener: (MediaCommand) -> Unit = {}

    private val _status = MutableStateFlow(MediaControlsStatus.IDLE)
    val status: StateFlow<MediaControlsStatus> = _status.asStateFlow()

    private class Shown(val item: NowPlaying, val track: DBusPath, val nanos: Long = System.nanoTime()) {
        fun positionNow(): Long {
            val passed = if (item.isPlaying) ((System.nanoTime() - nanos) / 1e6 * item.speed).toLong() else 0
            return (item.positionMillis + passed).coerceAtMost(item.durationMillis ?: Long.MAX_VALUE)
        }
    }

    @Volatile
    private var shown: Shown? = null

    // Only for the worker
    private var connection: DBusConnection? = null
    private var tracks = 0

    override fun onCommand(listener: (MediaCommand) -> Unit) {
        this.listener = listener
    }

    override fun show(item: NowPlaying?) {
        try {
            worker.execute { update(item) }
        } catch (_: RejectedExecutionException) {
            // Closed
        }
    }

    private fun update(item: NowPlaying?) {
        val last = shown
        if (item == null) {
            shown = null
            disconnect()
            _status.value = MediaControlsStatus.IDLE
            return
        }
        val isSameTrack = last?.item?.id == item.id
        val next = Shown(item, if (isSameTrack) last.track else DBusPath("/org/eu/nl/syu/ruina/track/${++tracks}"))
        val expected = if (isSameTrack) last.positionNow() else 0
        shown = next
        try {
            val open = connection
            if (open?.isConnected == true) {
                val before = last?.let(::playerProperties).orEmpty()
                val changes = playerProperties(next).filter { (name, value) -> before[name] != value }
                if (changes.isNotEmpty()) {
                    open.sendMessage(Properties.PropertiesChanged(PATH, PLAYER, changes.mapValues { it.value.toVariant() }, emptyList()))
                }
                // Others count on by themselves, so they only have to know about jumps
                if (abs(item.positionMillis - expected) > 1_500) {
                    open.sendMessage(MprisPlayer.Seeked(PATH, item.positionMillis * 1000))
                }
            } else if (last == null || open != null) {
                // Once for each time something is shown, not with every new position
                connection = null
                connect()
            }
        } catch (_: Exception) {
            // The library throws many kinds, also unchecked ones. None of them may stop the sound
            _status.value = MediaControlsStatus.UNAVAILABLE
            // Takes the library ten seconds when the bus is gone
            disconnect()
        }
    }

    private fun connect() {
        val address = bus ?: throw DBusException("no session bus")
        val new = DBusConnectionBuilder.forAddress(address).withShared(false).build()
        connection = new
        new.exportObject(PATH, Player())
        try {
            new.requestBusName(NAME)
        } catch (_: DBusException) {
            // Another one is running. This form is what the specification proposes
            new.requestBusName("$NAME.instance${ProcessHandle.current().pid()}")
        }
        _status.value = MediaControlsStatus.READY
    }

    private fun disconnect() {
        try {
            connection?.disconnect()
        } catch (_: Exception) {
        }
        connection = null
    }

    override fun close() {
        listener = {}
        show(null)
        worker.shutdown()
        worker.awaitTermination(2, TimeUnit.SECONDS)
    }

    /** Values as Kotlin has them, because variants can't be compared. */
    private fun playerProperties(shown: Shown): Map<String, Any> {
        val item = shown.item
        val metadata = buildMap<String, Any> {
            put("mpris:trackid", shown.track)
            put("xesam:title", item.title)
            item.artist?.let { put("xesam:artist", listOf(it)) }
            item.album?.let { put("xesam:album", it) }
            item.durationMillis?.let { put("mpris:length", it * 1000) }
            item.cover?.let { put("mpris:artUrl", Path.of(it).toUri().toString()) }
        }
        return mapOf(
            "PlaybackStatus" to if (item.isPlaying) "Playing" else "Paused",
            "Metadata" to metadata,
            "Rate" to item.speed.toDouble(),
            "CanGoNext" to item.canGoNext,
            "CanGoPrevious" to item.canGoPrevious,
            "CanSeek" to item.canSeek,
        )
    }

    private fun Any.toVariant(): Variant<*> = when (this) {
        is Map<*, *> -> Variant(entries.associate { (key, value) -> key as String to value!!.toVariant() }, "a{sv}")
        is List<*> -> Variant(map { it as String }.toTypedArray(), "as")
        else -> Variant(this)
    }

    /** What others on the bus see. Its functions are called on threads of the library. */
    private inner class Player : MprisRoot, MprisPlayer, Properties {
        private fun properties(of: String): Map<String, Any> = when (of) {
            ROOT -> mapOf(
                "Identity" to "Ruina", "DesktopEntry" to desktopEntry, "CanQuit" to false, "CanRaise" to true, "HasTrackList" to false,
                "SupportedUriSchemes" to emptyList<String>(), "SupportedMimeTypes" to emptyList<String>()
            )
            PLAYER -> shown?.let { shown ->
                playerProperties(shown) + mapOf(
                    "Position" to shown.positionNow() * 1000, "MinimumRate" to .25, "MaximumRate" to 4.0, "Volume" to 1.0,
                    "CanPlay" to true, "CanPause" to true, "CanControl" to true
                )
            }.orEmpty()
            else -> emptyMap()
        }

        @Suppress("UNCHECKED_CAST")
        override fun <A : Any?> Get(of: String, name: String): A =
            (properties(of)[name] ?: throw IllegalArgumentException("no property $name")).toVariant() as A

        override fun GetAll(of: String): Map<String, Variant<*>> = properties(of).mapValues { it.value.toVariant() }

        override fun <A : Any?> Set(of: String, name: String, value: A) {
            val plain = if (value is Variant<*>) value.value else value
            if (of == PLAYER && name == "Rate" && plain is Double && plain > 0) send(MediaCommand.SetSpeed(plain.toFloat()))
        }

        private fun send(command: MediaCommand) = listener(command)

        override fun Next() = send(MediaCommand.Next)
        override fun Previous() = send(MediaCommand.Previous)
        override fun Pause() = send(MediaCommand.Pause)
        override fun PlayPause() = send(MediaCommand.Toggle)
        override fun Stop() = send(MediaCommand.Stop)
        override fun Play() = send(MediaCommand.Play)
        override fun Seek(offset: Long) = send(MediaCommand.SeekBy(offset / 1000))

        override fun SetPosition(track: DBusPath, position: Long) {
            // Meant for a track that has just ended
            val now = shown?.takeIf { it.track.path == track.path } ?: return
            if (position >= 0 && position / 1000 <= (now.item.durationMillis ?: 0)) send(MediaCommand.SeekTo(position / 1000))
        }

        override fun OpenUri(uri: String) = Unit
        override fun Raise() = send(MediaCommand.ShowApp)
        override fun Quit() = Unit
        override fun getObjectPath() = PATH
    }

    private companion object {
        const val PATH = "/org/mpris/MediaPlayer2"
        const val NAME = "org.mpris.MediaPlayer2.ruina"
        const val ROOT = "org.mpris.MediaPlayer2"
        const val PLAYER = "org.mpris.MediaPlayer2.Player"

        fun sessionBus(): String? = System.getenv("DBUS_SESSION_BUS_ADDRESS")?.ifEmpty { null }
            ?: System.getenv("XDG_RUNTIME_DIR")?.let { "$it/bus" }?.takeIf { Files.exists(Path.of(it)) }?.let { "unix:path=$it" }
    }
}
