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
import org.eu.nl.syu.yareader.audio.AudioProblem
import org.eu.nl.syu.yareader.audio.AudioSource
import org.eu.nl.syu.yareader.audio.AudioState
import org.eu.nl.syu.yareader.audio.AudioStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Path
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.math.abs

/** Real libmpv, whose sound goes nowhere (`ao=null`). */
class MpvOutputTest {
    @get:Rule
    val limit: Timeout = Timeout.seconds(30)

    @get:Rule
    val folder = TemporaryFolder()
    private lateinit var output: MpvOutput

    @Before
    fun open() {
        assumeMpv()
        output = MpvOutput({ LibMpv.load() }, listOf("ao" to "null"))
    }

    @After
    fun close() {
        if (::output.isInitialized) output.close()
    }

    private fun file(name: String, content: ByteArray): AudioSource =
        AudioSource(folder.root.toPath().resolve(name).also { it.writeBytes(content) }.toString())

    private fun await(condition: (AudioState) -> Boolean): AudioState = runBlocking {
        try {
            withTimeout(8_000) { output.state.first(condition) }
        } catch (e: Exception) {
            throw AssertionError("still ${output.state.value}", e)
        }
    }

    @Test
    fun playsFromTheSavedPlaceToTheEnd() {
        output.open(file("a.wav", wav(20)), 18_000, 2f, playNow = true)
        assertEquals("the state is about the new file at once", AudioStatus.LOADING, output.state.value.status)
        val playing = await { it.status == AudioStatus.PLAYING }
        assertEquals(20_000L, playing.durationMillis)
        assertTrue(playing.positionMillis >= 18_000)
        val end = await { it.status == AudioStatus.ENDED }
        assertTrue("$end", end.isComplete && !end.isPlayWanted)
        // Places are told five times a second or less, which is more in the file at higher speeds
        assertTrue("$end", abs(20_000 - end.positionMillis) < 1_500)
    }

    @Test
    fun aFileThatWasCutOffEndsButIsNotComplete() {
        assumeProgram("ffmpeg")
        val whole = "${folder.root}/whole.mp3"
        run("ffmpeg", "-loglevel", "error", "-i", file("a.wav", wav(30)).location, whole)
        val bytes = File(whole).readBytes()
        output.open(file("cut.mp3", bytes.copyOf(bytes.size / 3)), 6_000, 4f, playNow = true)
        await { it.status == AudioStatus.PLAYING || it.status == AudioStatus.ENDED }
        val end = await { it.status == AudioStatus.ENDED }
        assertFalse("$end", end.isComplete)
        assertEquals(30_000.0, end.durationMillis!!.toDouble(), 200.0)
        assertTrue("$end", end.positionMillis < 11_000)
    }

    @Test
    fun startsPausedPausesAndSeeks() {
        val source = file("Глава №1 'x' \"y\" %d.wav", wav(60))
        output.open(source, 30_000, 1f, playNow = false)
        await { it.status == AudioStatus.PAUSED }
        Thread.sleep(300)
        assertEquals(30_000L, output.state.value.positionMillis)

        output.play()
        await { it.status == AudioStatus.PLAYING && it.positionMillis > 30_200 }
        output.seekTo(10_000)
        assertEquals("shown at once", 10_000L, output.state.value.positionMillis)
        await { it.positionMillis in 10_200..12_000 }
        output.pause()
        val paused = output.state.value
        Thread.sleep(600)
        assertTrue("$paused, then ${output.state.value}", output.state.value.positionMillis - paused.positionMillis in 0..400)
        val still = output.state.value
        Thread.sleep(400)
        assertEquals(still, output.state.value)
        assertEquals(AudioStatus.PAUSED, paused.status)

        output.stop()
        assertEquals(AudioState(), output.state.value)
    }

    @Test
    fun theLastOfManyFilesWins() {
        val files = (1..5).map { file("$it.wav", wav(10 + it)) }
        repeat(4) { files.forEach { output.open(it, 1_000, 1f, playNow = true) } }
        val playing = await { it.status == AudioStatus.PLAYING && it.positionMillis > 1_200 }
        assertEquals(files.last(), playing.source)
        assertEquals(15_000L, playing.durationMillis)
    }

    @Test
    fun speedChangesWhilePlaying() {
        output.open(file("a.wav", wav(60)), 0, 1f, playNow = true)
        await { it.positionMillis > 300 }
        output.setSpeed(4f)
        output.setVolume(.3f)
        val from = output.state.value.positionMillis
        Thread.sleep(1_500)
        val moved = output.state.value.positionMillis - from
        assertTrue("moved $moved ms", moved in 3_500..7_500)
        assertEquals(4f, output.state.value.speed)
    }

    @Test
    fun afterTheEndItBeginsAgain() {
        output.open(file("a.wav", wav(2)), 1_000, 4f, playNow = true)
        await { it.status == AudioStatus.ENDED }
        output.play()
        await { it.status == AudioStatus.PLAYING }
        await { it.status == AudioStatus.ENDED }
        output.seekTo(500)
        assertEquals(500L, await { it.status == AudioStatus.PAUSED }.positionMillis)
    }

    @Test
    fun whatCannotBePlayedIsTold() {
        val folderSource = AudioSource(folder.newFolder("book.mp3").toString())
        val cases = mapOf(
            AudioSource("/nowhere/at/all.mp3") to AudioProblem.FILE_MISSING,
            AudioSource("http://127.0.0.1/x.mp3") to AudioProblem.FILE_MISSING,
            folderSource to AudioProblem.NOT_AUDIO,
            file("text.mp3", "This is no sound".toByteArray()) to AudioProblem.NOT_AUDIO,
            file("empty.mp3", ByteArray(0)) to AudioProblem.NOT_AUDIO,
            file("cover.mp3", picture(20, 20)) to AudioProblem.NOT_AUDIO,
        )
        for ((source, problem) in cases) {
            output.open(source, 5_000, 1f, playNow = true)
            val failed = await { it.status == AudioStatus.FAILED }
            assertEquals(source.location, problem, failed.problem)
            assertEquals("the place is kept", 5_000L, failed.positionMillis)
        }
        output.open(file("good.wav", wav(5)), 0, 1f, playNow = true)
        assertNull(await { it.status == AudioStatus.PLAYING }.problem)
    }

    @Test
    fun aPlaylistInDisguiseOpensNothing() {
        ServerSocket(0, 5, InetAddress.getLoopbackAddress()).use { server ->
            server.soTimeout = 700
            val address = "http://127.0.0.1:${server.localPort}/x.mp3"
            val other = file("other.wav", wav(5)).location
            val lists = mapOf(
                "net.mp3" to "#EXTM3U\n$address\n",
                "local.mp3" to "#EXTM3U\n$other\n",
                "stream.m4b" to "#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXTINF:10,\n$address\n#EXT-X-ENDLIST\n",
                "concat.mp3" to "ffconcat version 1.0\nfile '$address'\n",
                "list.m4a" to "[playlist]\nFile1=$address\nNumberOfEntries=1\n",
            )
            for ((name, text) in lists) {
                output.open(file(name, text.toByteArray()), 0, 1f, playNow = true)
                assertEquals(name, AudioProblem.NOT_AUDIO, await { it.status == AudioStatus.FAILED }.problem)
            }
            val connection = runCatching { server.accept() }
            assertTrue("a file made a connection", connection.isFailure)
        }
    }

    @Test
    fun withoutLibmpvItSaysSo() {
        MpvOutput({ LibMpv.load("libmpv-not-there.so.2", "libmpv-not-there.so.1") }, emptyList()).use { missing ->
            missing.open(file("a.wav", wav(1)), 0, 1f, playNow = true)
            val failed = runBlocking { withTimeout(5_000) { missing.state.first { it.status == AudioStatus.FAILED } } }
            assertEquals(AudioProblem.NO_PLAYER, failed.problem)
            missing.play()
            missing.pause()
            missing.stop()
        }
    }

    @Test
    fun aDeviceThatDoesNotWorkIsTold() {
        // Fails like a missing device, but is far away from the real ones
        MpvOutput({ LibMpv.load() }, listOf("ao" to "pcm", "ao-pcm-file" to "/nowhere/at/all.wav")).use { broken ->
            broken.open(file("a.wav", wav(5)), 2_000, 1f, playNow = true)
            val failed = runBlocking { withTimeout(8_000) { broken.state.first { it.status == AudioStatus.FAILED } } }
            assertEquals(AudioProblem.NO_DEVICE, failed.problem)
        }
    }

    @Test
    fun anotherPartOfTheProgramMayChangeHowNumbersAreWritten() {
        // As GTK does. If the system has no such language this only shows that a second player works
        val library = assumeMpv()
        val first = library.open(listOf("ao" to "null"))!!
        TestLocale.useSystemNumbers()
        assertEquals(0, first.set("speed", 1.5))
        assertEquals(1.5, first.double("speed")!!, 0.0)
        val second = library.open(listOf("ao" to "null"))
        assertTrue(second != null)
        first.destroy()
        second!!.destroy()
    }

    @Test
    fun closingTwiceAndUsingItAfterwardsIsHarmless() {
        output.open(file("a.wav", wav(5)), 0, 1f, playNow = true)
        await { it.status == AudioStatus.PLAYING }
        output.close()
        output.close()
        output.play()
        output.open(AudioSource(Path.of("/x").toString()), 0, 1f, true)
        assertEquals(AudioStatus.EMPTY, output.state.value.status)
    }
}
