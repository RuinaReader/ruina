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

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.eu.nl.syu.yareader.playback.MediaCommand
import org.eu.nl.syu.yareader.playback.NowPlaying
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** On a private bus, read and commanded by `busctl`, so that something other than the same library agrees. */
class MprisControlsTest {
    @get:Rule
    val limit: Timeout = Timeout.seconds(30)

    private lateinit var folder: Path
    private var daemon: Process? = null
    private lateinit var address: String
    private val name = "org.mpris.MediaPlayer2.ruina"
    private val path = "/org/mpris/MediaPlayer2"
    private val player = "org.mpris.MediaPlayer2.Player"

    private val chapter = NowPlaying(
        "7/1", "Глава 2: Середина", artist = "Writer", album = "The Book", cover = "/tmp/a cover.png", isPlaying = false,
        positionMillis = 20_000, durationMillis = 60_000, speed = 1.5f, canGoPrevious = false, canSeek = true
    )

    @Before
    fun startBus() {
        assumeProgram("dbus-daemon")
        assumeProgram("busctl")
        assumeProgram("dbus-send")
        folder = Files.createTempDirectory("ruina")
        val process = ProcessBuilder("dbus-daemon", "--session", "--nofork", "--print-address", "--address=unix:path=$folder/bus")
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        daemon = process
        address = process.inputReader().readLine()
    }

    @After
    fun stopBus() {
        daemon?.destroy()
        daemon?.waitFor(5, TimeUnit.SECONDS)
        if (::folder.isInitialized) folder.toFile().deleteRecursively()
    }

    private fun busctl(vararg arguments: String) = run("busctl", "--address=$address", "--no-pager", *arguments).trim()
    private fun property(property: String, of: String = player) = busctl("get-property", name, path, of, property)
    private fun call(method: String, vararg arguments: String) = busctl("call", name, path, player, method, *arguments)

    private fun MprisControls.await(status: MediaControlsStatus) = runBlocking { withTimeout(10_000) { this@await.status.first { it == status } } }

    @Test
    fun showsWhatIsPlayingAndPassesOnTheKeys() {
        val commands = LinkedBlockingQueue<MediaCommand>()
        fun next() = commands.poll(5, TimeUnit.SECONDS)
        MprisControls(address).use { controls ->
            controls.onCommand { commands += it }
            controls.show(chapter)
            controls.await(MediaControlsStatus.READY)
            assertEquals("s \"Ruina\"", property("Identity", "org.mpris.MediaPlayer2"))
            assertEquals("s \"Paused\"", property("PlaybackStatus"))
            assertEquals("x 20000000", property("Position"))
            assertEquals("d 1.5", property("Rate"))
            assertEquals("b false", property("CanGoPrevious"))
            val metadata = busctl("--json=short", "get-property", name, path, player, "Metadata")
            for (part in listOf(
                "\"xesam:title\":{\"type\":\"s\",\"data\":\"Глава 2: Середина\"}", "\"xesam:artist\":{\"type\":\"as\",\"data\":[\"Writer\"]}",
                "\"mpris:length\":{\"type\":\"x\",\"data\":60000000}", "\"data\":\"file:///tmp/a%20cover.png\"",
                "\"mpris:trackid\":{\"type\":\"o\",\"data\":\"/org/eu/nl/syu/ruina/track/1\"}"
            )) assertTrue("$part in $metadata", part in metadata)
            assertTrue("described to those who ask", "Metadata" in busctl("introspect", name, path, player))

            call("PlayPause")
            assertEquals(MediaCommand.Toggle, next())
            call("Next")
            assertEquals(MediaCommand.Next, next())
            call("Seek", "x", "--", "-5000000")
            assertEquals(MediaCommand.SeekBy(-5_000), next())
            call("SetPosition", "ox", "/org/eu/nl/syu/ruina/track/1", "30000000")
            assertEquals(MediaCommand.SeekTo(30_000), next())
            call("SetPosition", "ox", "/another/track", "30000000")
            busctl("set-property", name, path, player, "Rate", "d", "2")
            assertEquals("the one for another track is ignored", MediaCommand.SetSpeed(2f), next())

            controls.show(chapter.copy(isPlaying = true))
            while (property("PlaybackStatus") != "s \"Playing\"") Thread.sleep(20)
            val first = property("Position").removePrefix("x ").toLong()
            Thread.sleep(300)
            val moved = property("Position").removePrefix("x ").toLong() - first
            assertTrue("counts on by itself at its speed: $moved", moved in 400_000..2_000_000)

            controls.show(null)
            controls.await(MediaControlsStatus.IDLE)
            assertFalse("the keys go to other players now", name in busctl("list"))
            controls.show(chapter)
            controls.await(MediaControlsStatus.READY)
            assertEquals("s \"Paused\"", property("PlaybackStatus"))
        }
        assertFalse(name in busctl("list"))
    }

    @Test
    fun othersAreToldOfChangesAndJumpsOnly() {
        val log = folder.resolve("log").toFile()
        val monitor = ProcessBuilder("busctl", "--address=$address", "--json=short", "monitor", "--match=type='signal',path='$path'")
            .redirectErrorStream(true).redirectOutput(log).start()
        try {
            // It says nothing itself when it is ready
            while (log.length() == 0L) {
                run("dbus-send", "--bus=$address", "--type=signal", path, "org.example.Test.Ready")
                Thread.sleep(50)
            }
            MprisControls(address).use { controls ->
                controls.show(chapter)
                controls.show(chapter.copy(positionMillis = 20_200))
                controls.show(chapter.copy(positionMillis = 40_000))
                controls.show(chapter.copy(positionMillis = 40_000, isPlaying = true))
                controls.show(chapter.copy(id = "7/2", title = "Chapter 3", positionMillis = 0, isPlaying = true))
                controls.await(MediaControlsStatus.READY)
                while ("Chapter 3" !in log.readText()) Thread.sleep(20)
            }
        } finally {
            monitor.destroy()
            monitor.waitFor(5, TimeUnit.SECONDS)
        }
        val signals = log.readLines().filter { "org.example.Test" !in it }
        assertEquals(signals.joinToString("\n"), listOf("Seeked", "PropertiesChanged", "PropertiesChanged"),
            signals.map { it.substringAfter("\"member\":\"").substringBefore('"') })
        assertTrue(signals[0], "40000000" in signals[0])
        assertFalse("only what is new", "Metadata" in signals[1])
    }

    @Test
    fun aSecondPlayerGetsAnotherName() {
        MprisControls(address).use { first ->
            first.show(chapter)
            first.await(MediaControlsStatus.READY)
            MprisControls(address).use { second ->
                second.show(chapter)
                second.await(MediaControlsStatus.READY)
                assertTrue("$name.instance${ProcessHandle.current().pid()}" in busctl("list"))
            }
        }
    }

    @Test
    fun withoutABusItOnlySaysSo() {
        for (nothing in listOf(null, "unix:path=$folder/nothing", "nonsense")) MprisControls(nothing).use {
            it.show(chapter)
            it.await(MediaControlsStatus.UNAVAILABLE)
            it.show(chapter.copy(isPlaying = true))
            it.show(null)
        }
    }

    @Test
    fun theBusMayGoAwayWhileItPlays() {
        MprisControls(address).use { controls ->
            controls.show(chapter)
            controls.await(MediaControlsStatus.READY)
            stopBus()
            repeat(20) {
                controls.show(chapter.copy(isPlaying = it % 2 == 0))
                Thread.sleep(50)
            }
            controls.await(MediaControlsStatus.UNAVAILABLE)
        }
    }
}
