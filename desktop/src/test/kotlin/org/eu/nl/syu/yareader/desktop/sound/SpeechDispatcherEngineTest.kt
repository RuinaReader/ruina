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
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.eu.nl.syu.yareader.desktop.sound.FakeSpeechService.Behaviour
import org.eu.nl.syu.yareader.tts.SpeechProblem
import org.eu.nl.syu.yareader.tts.SpeechResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeText

/** The engine with a service that only pretends to speak. The real one is in [RealSpeechTest]. */
class SpeechDispatcherEngineTest {
    @get:Rule
    val limit: Timeout = Timeout.seconds(40)

    // Not JUnit's folder: paths of sockets must be short
    private lateinit var runtime: Path
    private lateinit var configuration: Path
    private val memory = object : SpeechMemory {
        override var experience: SpeechExperience? = null
    }
    private val open = ArrayList<AutoCloseable>()

    @Before
    fun createFolders() {
        runtime = Files.createTempDirectory("ruina")
        configuration = runtime.resolve("etc").createDirectories()
        configuration.resolve("speechd.conf").writeText("AudioOutputMethod \"pulse\"\n")
        runtime.resolve("pipewire-0").writeText("")
    }

    @After
    fun closeAll() {
        open.asReversed().forEach { it.close() }
        runtime.toFile().deleteRecursively()
    }

    private val socket get() = runtime.resolve("speech-dispatcher/speechd.sock")
    private val ownTexts get() = runtime.resolve("ruina/own-texts").let { if (it.exists()) Files.readAllLines(it) else emptyList() }

    private fun system(voices: List<String>? = null, behaviour: (String) -> Behaviour = { Behaviour.Normal }): FakeSpeechService {
        Files.deleteIfExists(socket)
        val service = if (voices == null) FakeSpeechService(socket, behaviour = behaviour) else FakeSpeechService(socket, voices, behaviour)
        return service.also { open += it }
    }

    private fun engine(
        service: SpeechService = SpeechService.AUTOMATIC, mode: String = "", version: String = "1.0", program: List<String>? = null
    ): SpeechDispatcherEngine {
        val java = Path.of(System.getProperty("java.home"), "bin/java").toString()
        // The class path as a variable, because the user's own must not be needed
        val variables = mapOf(
            "XDG_RUNTIME_DIR" to "$runtime", "HOME" to "$runtime", "FAKE_MODE" to mode, "FAKE_VERSION" to version,
            "CLASSPATH" to System.getProperty("java.class.path")
        )
        val fake = program ?: listOf(java, "-Xmx32m", "-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC", FakeSpeechService::class.java.name)
        return SpeechDispatcherEngine(service, memory, SpeechPrograms(variables, fake, configuration), beginMillis = 1_000).also { open += it }
    }

    private fun test(work: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(30_000, work) }

    /** So short that its limit is about five seconds before anything is known about the voice, and less than one afterwards. */
    private suspend fun SpeechDispatcherEngine.learn() = repeat(3) { assertEquals(SpeechResult.Spoken, speak("Sentence number $it, to learn")) }

    @Test
    fun speaksWithTheSettings() = test {
        val service = system()
        val engine = engine()
        engine.configure(voice = null, language = "rus", rate = 2f, volume = .5f)
        assertEquals(SpeechResult.Spoken, engine.speak("Первая строка\n.вторая\r\n.\r\n..."))
        assertEquals(listOf("Первая строка\n.вторая\n.\n..."), service.texts)
        for (command in listOf("PRIORITY message", "LANGUAGE ru", "RATE 59", "VOLUME -50")) assertTrue(command, "SET self $command" in service.received)

        val before = service.received.size
        engine.speak("next")
        assertEquals("nothing is set twice", listOf("SPEAK"), service.received.drop(before))
        engine.configure(voice = "en/English+Adam", language = "rus", rate = 1f, volume = 1f)
        engine.speak("next")
        for (command in listOf("LANGUAGE en", "SYNTHESIS_VOICE English+Adam", "RATE 0", "VOLUME 0")) assertTrue(command, "SET self $command" in service.received)
        engine.configure(voice = null, language = null, rate = 1f, volume = 1f)
        engine.speak("next")
        assertEquals("back to the user's own voice", 2, service.received.count { it == "SET self PRIORITY message" })
    }

    @Test
    fun cancellingStopsTheSoundFirst() = test {
        val service = system { if (it == "long") Behaviour.Takes(60_000) else Behaviour.Normal }
        val engine = engine()
        engine.prepare()
        val speaking = launch { engine.speak("long") }
        while (service.texts.isEmpty()) delay(5)
        speaking.cancelAndJoin()
        assertEquals("STOP self", service.received.last())
        assertEquals(SpeechResult.Spoken, engine.speak("short"))

        // Whenever it is cancelled, the next one has to find everything in order
        for (wait in 0L..12L) {
            val job = launch { engine.speak("long") }
            delay(wait / 2)
            job.cancelAndJoin()
            assertEquals(SpeechResult.Spoken, engine.speak("short"))
        }
    }

    @Test
    fun aMissingEndChangesToTheOwnServiceOnce() = test {
        val service = system { if ("lost" in it) Behaviour.NoEnd else Behaviour.Normal }
        val engine = engine()
        engine.learn()
        val start = System.nanoTime()
        assertEquals(SpeechResult.Stalled, engine.speak("This one is lost"))
        assertTrue("waited too long", System.nanoTime() - start < 5_000_000_000)
        assertEquals("STOP self", service.received.last())
        assertEquals(SpeechResult.Spoken, engine.speak("This one is lost elsewhere"))
        assertEquals("not read twice", listOf("This one is lost elsewhere"), ownTexts)
        assertEquals(SpeechExperience("speech-dispatcher 1.0", isOwnBetter = true), memory.experience)
        assertNull(engine.advice.value)
        engine.close()
        assertEquals("nothing is left", listOf("own-texts"), runtime.resolve("ruina").toFile().list()!!.toList())

        val spoken = service.texts.size
        val nextStart = engine()
        assertEquals(SpeechResult.Spoken, nextStart.speak("lost after a restart"))
        assertEquals("the system's isn't used any more", spoken, service.texts.size)

        val afterUpdate = engine(version = "2.0")
        assertEquals(SpeechResult.Spoken, afterUpdate.speak("after an update"))
        assertEquals("the system's gets another chance", "after an update", service.texts.last())
    }

    @Test
    fun anOwnServiceThatIsNoBetterIsGivenUp() = test {
        val service = system { if ("lost" in it) Behaviour.NoEnd else Behaviour.Normal }
        val engine = engine(mode = "no sound")
        engine.learn()
        assertEquals(SpeechResult.Stalled, engine.speak("This one is lost"))
        assertEquals(SpeechResult.Spoken, engine.speak("This was not heard at first"))
        assertEquals("so the system's says it again", "This was not heard at first", service.texts.last())
        assertEquals(listOf("This was not heard at first"), ownTexts)
        assertEquals(SpeechExperience("speech-dispatcher 1.0", isOwnBetter = false), memory.experience)
        assertEquals(SpeechAdvice.USE_PIPEWIRE, engine.advice.value)

        val start = System.nanoTime()
        assertEquals(SpeechResult.Stalled, engine.speak("lost again"))
        assertTrue("now it doesn't wait long", System.nanoTime() - start < 1_500_000_000)
        engine.close()

        val nextStart = engine()
        assertEquals(SpeechResult.Spoken, nextStart.speak("after a restart"))
        assertEquals("after a restart", service.texts.last())
        assertNull("told only once", nextStart.advice.value)
    }

    @Test
    fun anOwnServiceThatStallsAtOnceIsGivenUp() = test {
        val service = system { if ("lost" in it) Behaviour.NoEnd else Behaviour.Normal }
        val engine = engine(mode = "stalls")
        engine.learn()
        engine.speak("lost")
        assertEquals(SpeechResult.Spoken, engine.speak("said twice"))
        assertEquals("said twice", service.texts.last())
        assertEquals(false, memory.experience?.isOwnBetter)
    }

    @Test
    fun withoutPipeWireItStaysWithTheSystem() = test {
        Files.delete(runtime.resolve("pipewire-0"))
        val service = system { if ("lost" in it) Behaviour.NoEnd else Behaviour.Normal }
        val engine = engine()
        engine.learn()
        assertEquals(SpeechResult.Stalled, engine.speak("lost"))
        assertEquals(SpeechResult.Spoken, engine.speak("goes on"))
        assertEquals("goes on", service.texts.last())
        assertEquals(SpeechAdvice.USE_PIPEWIRE, engine.advice.value)
        assertEquals(SpeechProblem.NOT_WORKING, engine(SpeechService.OWN).prepare())
    }

    @Test
    fun theSettingOverrulesTheChange() = test {
        val service = system { if ("lost" in it) Behaviour.NoEnd else Behaviour.Normal }
        val engine = engine(SpeechService.SYSTEM)
        engine.learn()
        assertEquals(SpeechResult.Stalled, engine.speak("lost"))
        assertEquals(SpeechResult.Spoken, engine.speak("still here"))
        assertEquals("still here", service.texts.last())
        assertTrue(ownTexts.isEmpty())
        engine.service = SpeechService.OWN
        assertEquals(SpeechResult.Spoken, engine.speak("moved"))
        assertEquals(listOf("moved"), ownTexts)
        assertNull("only the automatic choice remembers", memory.experience)
    }

    @Test
    fun aSentenceThatNeverBeganIsSaidAgain() = test {
        val service = system { Behaviour.NoBegin }
        val engine = engine()
        assertEquals(SpeechResult.Spoken, engine.speak("Hello"))
        assertEquals(listOf("Hello"), service.texts)
        assertEquals(listOf("Hello"), ownTexts)
    }

    @Test
    fun aLostConnectionIsMadeAgain() = test {
        var deaths = 1
        val service = system { if (it == "deadly" && deaths-- > 0) Behaviour.Dies else Behaviour.Normal }
        val engine = engine()
        assertEquals(SpeechResult.Spoken, engine.speak("deadly"))
        assertEquals(2, service.texts.size)
        deaths = 100
        assertEquals(SpeechResult.Failed(SpeechProblem.NOT_WORKING), engine.speak("deadly"))
        deaths = 0
        assertEquals(SpeechResult.Spoken, engine.speak("deadly"))
    }

    @Test
    fun anInterruptedSentenceIsSaidAgainButNotForever() = test {
        val service = system { Behaviour.Interrupted }
        assertEquals(SpeechResult.Spoken, engine().speak("Hello"))
        assertEquals(2, service.texts.size)
    }

    @Test
    fun voicesAreGroupedByLanguage() = test {
        system(listOf("Russian\tru\tnone", "British\ten-GB\tnone", "British+Adam\ten-GB\tAdam", "American\ten-US\tnone", "Odd one\tfi\tfemale"))
        val engine = engine()
        assertEquals(listOf("en-GB/British", "en-US/American", "fi/Odd one", "ru/Russian"), engine.voices().map { it.id })
        assertEquals(listOf("British", "British+Adam", "American"), engine.voices("en").map { it.name })
        assertTrue(engine.voices("de").isEmpty())
    }

    @Test
    fun noVoiceIsToldInsteadOfSpeakingAnErrorMessage() = test {
        val service = system(listOf("dummy\ten\tnone"))
        val engine = engine()
        assertEquals(SpeechProblem.NO_VOICE, engine.prepare())
        assertTrue(engine.voices().isEmpty())
        assertEquals(SpeechResult.Failed(SpeechProblem.NO_VOICE), engine.speak("Hello"))
        assertTrue(service.texts.isEmpty())
        assertNull(memory.experience)
    }

    @Test
    fun aMissingServiceIsTold() = test {
        assertEquals(SpeechProblem.NOT_INSTALLED, engine(program = listOf("/nowhere/speech-dispatcher")).prepare())
        assertEquals(SpeechProblem.SWITCHED_OFF, engine().prepare())
        assertEquals(SpeechResult.Failed(SpeechProblem.SWITCHED_OFF), engine().speak("Hello"))
    }

    @Test
    fun closingWhileItSpeaksEndsEverything() = test {
        system { Behaviour.Takes(60_000) }
        val engine = engine()
        engine.prepare()
        val result = async { engine.speak("long") }
        delay(100)
        engine.close()
        assertEquals(SpeechResult.Failed(SpeechProblem.NOT_WORKING), result.await())
        assertEquals(SpeechProblem.NOT_WORKING, engine.prepare())
    }
}
