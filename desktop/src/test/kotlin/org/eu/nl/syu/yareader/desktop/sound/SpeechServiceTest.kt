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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.nio.file.Files
import java.nio.file.Path

class SpeechServiceTest {
    @get:Rule
    val limit: Timeout = Timeout.seconds(10)

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun speedsAreTranslatedBetweenTheMeasuredPoints() {
        assertEquals(listOf(-100, -100, -46, 0, 30, 59, 100, 100), listOf(.3f, .49f, .75f, 1f, 1.5f, 2f, 2.61f, 3.5f).map(SpeechSpeed::toService))
        assertEquals(0, SpeechSpeed.toService(Float.NaN))
        assertEquals(2.61f, SpeechSpeed.effective(3.5f))
    }

    @Test
    fun onlyTheSoundOutputOfTheConfigurationChanges() {
        val from = folder.newFolder("user").toPath()
        val elsewhere = folder.newFolder("dotfiles").toPath()
        Files.writeString(elsewhere.resolve("espeak-ng.conf"), "Debug 0\n")
        Files.createDirectories(from.resolve("modules"))
        Files.createSymbolicLink(from.resolve("modules/espeak-ng.conf"), elsewhere.resolve("espeak-ng.conf"))
        Files.write(from.resolve("voice.onnx"), ByteArray(1_100_000))
        val text = "DefaultRate 10\n# AudioOutputMethod \"alsa\"\n  audiooutputmethod \"pulse\"\nInclude \"clients/*.conf\"\n# \u00e9\u00ff\n"
        Files.write(from.resolve("speechd.conf"), text.toByteArray(Charsets.ISO_8859_1))

        val to = folder.root.toPath().resolve("copy")
        OwnSpeechService.copyConfiguration(from, to)
        assertEquals(
            "DefaultRate 10\n# AudioOutputMethod \"alsa\"\nInclude \"clients/*.conf\"\n# \u00e9\u00ff\nAudioOutputMethod \"pipewire\"\n",
            Files.readString(to.resolve("speechd.conf"), Charsets.ISO_8859_1)
        )
        assertEquals("Debug 0\n", Files.readString(to.resolve("modules/espeak-ng.conf")))
        assertTrue("big files aren't copied into memory", Files.isSymbolicLink(to.resolve("voice.onnx")))
    }

    @Test
    fun theUsersConfigurationComesFirst() {
        val system = folder.newFolder("etc").toPath().also { Files.writeString(it.resolve("speechd.conf"), "") }
        val home = folder.newFolder("home").toPath()
        val programs = SpeechPrograms(mapOf("HOME" to "$home"), systemConfiguration = system)
        assertEquals(system, programs.configuration())
        val own = Files.createDirectories(home.resolve(".config/speech-dispatcher"))
        assertEquals("a folder without the main file doesn't count", system, programs.configuration())
        Files.writeString(own.resolve("speechd.conf"), "")
        assertEquals(own, programs.configuration())
    }

    @Test
    fun findsTheSystemsSocket() {
        fun socket(vararg variables: Pair<String, String>) = SpeechPrograms(mapOf(*variables)).systemSocket()?.toString()
        assertEquals("/run/x/speech-dispatcher/speechd.sock", socket("XDG_RUNTIME_DIR" to "/run/x"))
        assertEquals("/a/b", socket("XDG_RUNTIME_DIR" to "/run/x", "SPEECHD_ADDRESS" to "unix_socket:/a/b"))
        assertEquals("never over the network", "/run/x/speech-dispatcher/speechd.sock",
            socket("XDG_RUNTIME_DIR" to "/run/x", "SPEECHD_ADDRESS" to "inet_socket:example.org:6560"))
        assertEquals("/h/.cache/speech-dispatcher/speechd.sock", socket("HOME" to "/h"))
        assertNull(socket())
    }

    @Test
    fun experienceIsKeptInAFile() {
        val file: Path = folder.root.toPath().resolve("new/speech")
        val memory = SpeechMemoryFile(file)
        assertNull(memory.experience)
        memory.experience = SpeechExperience("speech-dispatcher 0.12.1", isOwnBetter = true)
        assertEquals(SpeechExperience("speech-dispatcher 0.12.1", isOwnBetter = true), SpeechMemoryFile(file).experience)
        memory.experience = SpeechExperience("speech-dispatcher 0.13", isOwnBetter = false)
        assertEquals(SpeechExperience("speech-dispatcher 0.13", isOwnBetter = false), SpeechMemoryFile(file).experience)
        Files.writeString(file, "nonsense")
        assertNull(memory.experience)
        memory.experience = null
        assertFalse(Files.exists(file))
    }
}
