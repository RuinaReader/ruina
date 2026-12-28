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

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.eu.nl.syu.yareader.tts.SpeechProblem
import org.eu.nl.syu.yareader.tts.SpeechResult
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
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.system.measureTimeMillis

/**
 * The real speech-dispatcher with eSpeak NG, in a sandbox whose sound goes nowhere. The user's service is never touched.
 * With `RUINA_SLOW_TESTS=1` it also provokes real lost ends, which takes some minutes.
 */
class RealSpeechTest {
    @get:Rule
    val limit: Timeout = Timeout.seconds(420)

    private lateinit var folder: Path
    private lateinit var script: Path
    private lateinit var configuration: Path
    private var session: Process? = null
    private val open = ArrayList<AutoCloseable>()
    private val memory = object : SpeechMemory {
        override var experience: SpeechExperience? = null
    }

    @Before
    fun prepare() {
        for (program in listOf("bwrap", "dbus-run-session", "pipewire", "wireplumber", "speech-dispatcher", "espeak-ng")) assumeProgram(program)
        val installed = Path.of("/etc/speech-dispatcher")
        skipUnless(installed.resolve("speechd.conf").exists(), "speech-dispatcher has no configuration in /etc")
        folder = Files.createTempDirectory("ruina")
        folder.resolve("log").createDirectories()
        script = folder.resolve("private-sound.sh")
        Files.write(script, javaClass.getResourceAsStream("/sound/private-sound.sh")!!.readBytes())
        configuration = folder.resolve("config")
        OwnSpeechService.copyConfiguration(installed, configuration)
    }

    @After
    fun closeAll() {
        open.forEach { it.close() }
        session?.destroy()
        session?.waitFor(5, TimeUnit.SECONDS)
        if (::folder.isInitialized) folder.toFile().deleteRecursively()
    }

    private val socket get() = folder.resolve("speech-dispatcher/speechd.sock").also { it.parent.createDirectories() }

    /** Starts the private sound and in it what takes the place of the system's service. */
    private fun startSession(vararg more: String, pulse: Boolean = false) {
        val command = listOf(
            "bash", "$script", "$folder", "session", "speech-dispatcher", "--run-single", "--timeout", "0", "--communication-method",
            "unix_socket", "--socket-path", "$socket", "--config-dir", "$configuration", "--log-dir", "$folder/log", "--pid-file", "$folder/pid"
        ) + more
        val builder = ProcessBuilder(command).apply { environment()["PULSE"] = if (pulse) "1" else "" }
        session = builder.redirectErrorStream(true).redirectOutput(folder.resolve("session.log").toFile()).start()
        val end = System.nanoTime() + 10_000_000_000
        while (!socket.exists()) {
            check(System.nanoTime() < end && session!!.isAlive) { "no private speech service: ${Files.readString(folder.resolve("session.log"))}" }
            Thread.sleep(50)
        }
    }

    private fun engine(service: SpeechService): SpeechDispatcherEngine {
        val variables = mapOf("PATH" to System.getenv("PATH"), "XDG_RUNTIME_DIR" to "$folder", "HOME" to "$folder/home")
        val programs = SpeechPrograms(variables, listOf("bash", "$script", "$folder"), configuration)
        return SpeechDispatcherEngine(service, memory, programs).also { open += it }
    }

    private fun test(seconds: Long = 40, work: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(seconds * 1000, work) }

    @Test
    fun speaksStopsAndKnowsItsVoices() = test {
        startSession()
        val engine = engine(SpeechService.SYSTEM)
        assertEquals(null, engine.prepare())
        val voices = engine.voices()
        assertTrue("${voices.size} voices", voices.size in 50..400)
        val russian = voices.first { it.language == "ru" }
        assertTrue(engine.voices("en").size > voices.count { it.language.startsWith("en") })

        engine.configure(null, "en", 2.61f, 1f)
        for (text in listOf("The first sentence.", "...", ".", "* * *", "\"1984\" & 50 % < 60 €", "😀", "Привет")) {
            assertEquals(text, SpeechResult.Spoken, engine.speak(text))
        }
        engine.configure(russian.id, null, 2.61f, .5f)
        assertEquals(SpeechResult.Spoken, engine.speak("Всё смешалось в доме Облонских."))

        engine.configure(null, "en", 1f, 1f)
        val normal = measureTimeMillis { engine.speak("This sentence is spoken twice, at two speeds.") }
        engine.configure(null, "en", 2f, 1f)
        val fast = measureTimeMillis { engine.speak("This sentence is spoken twice, at two speeds.") }
        assertTrue("$normal ms, at double speed $fast ms", fast in normal * 35 / 100..normal * 75 / 100)

        val speaking = launch { engine.speak("A long sentence that is going to be stopped somewhere in the middle of all its many words.") }
        delay(600)
        val stopping = measureTimeMillis { speaking.cancelAndJoin() }
        assertTrue("silent after $stopping ms", stopping < 500)
        assertEquals(SpeechResult.Spoken, engine.speak("And on."))
    }

    @Test
    fun theOwnServiceSpeaksAndIsGoneAfterwards() = test {
        startSession()
        val engine = engine(SpeechService.OWN)
        engine.configure(null, "en", 2.61f, 1f)
        repeat(3) { assertEquals(SpeechResult.Spoken, engine.speak("Sentence number $it")) }
        val ruina = folder.resolve("ruina").toFile()
        assertEquals(1, ruina.list()!!.size)
        engine.close()
        assertEquals(0, ruina.list()!!.size)
        val left = ProcessHandle.allProcesses().filter { it.info().commandLine().orElse("").contains("$ruina/") }.count()
        assertEquals("processes left", 0L, left)
    }

    @Test
    fun withoutVoicesItSaysSo() = test {
        val modules = listOf("/usr/lib/speech-dispatcher/speech-dispatcher-modules", "/usr/lib/speech-dispatcher-modules",
            "/usr/lib/x86_64-linux-gnu/speech-dispatcher-modules", "/usr/libexec/speech-dispatcher-modules")
        val dummy = modules.map { Path.of(it, "sd_dummy") }.firstOrNull { it.exists() }
        skipUnless(dummy != null, "the module sd_dummy of speech-dispatcher wasn't found")
        val only = folder.resolve("only-dummy").createDirectories()
        Files.createSymbolicLink(only.resolve("sd_dummy"), dummy!!)
        val file = configuration.resolve("speechd.conf")
        Files.writeString(file, Files.readString(file) + "AddModule \"espeak-ng\" \"sd_espeak-ng\" \"espeak-ng.conf\"\n")
        startSession("--module-dir", "$only")
        assertEquals(SpeechProblem.NO_VOICE, engine(SpeechService.AUTOMATIC).prepare())
    }

    @Test
    fun realLostEndsLeadToTheOwnService() = test(400) {
        skipUnless(System.getenv("RUINA_SLOW_TESTS") == "1", "RUINA_SLOW_TESTS isn't set")
        assumeProgram("pipewire-pulse")
        val file = configuration.resolve("speechd.conf")
        Files.writeString(file, Files.readString(file).replace("AudioOutputMethod \"pipewire\"", "AudioOutputMethod \"pulse\""))
        startSession(pulse = true)
        val engine = engine(SpeechService.AUTOMATIC)
        engine.configure(null, "en", 2.61f, 1f)
        val results = (1..100).map { number ->
            var result: SpeechResult? = null
            val millis = measureTimeMillis { result = engine.speak("This is sentence number $number") }
            if (result != SpeechResult.Spoken) println("$number: $result after $millis ms")
            result
        }
        println("spoken ${results.count { it == SpeechResult.Spoken }}, stalled ${results.count { it == SpeechResult.Stalled }}, ${memory.experience}")
        assertFalse(results.any { it is SpeechResult.Failed })
        assertTrue("stalls once at most", results.count { it == SpeechResult.Stalled } <= 1)
    }
}
