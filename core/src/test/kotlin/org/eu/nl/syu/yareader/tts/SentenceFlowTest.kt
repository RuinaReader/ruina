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

package org.eu.nl.syu.yareader.tts

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.eu.nl.syu.yareader.tts.SentenceFlowState.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceFlowTest {
    private class Book(vararg val sentences: String) : SentenceSource {
        var place = 0
        override suspend fun current() = sentences.getOrNull(place)
        override suspend fun next() = sentences.getOrNull(place + 1)?.also { place++ }
        override suspend fun previous() = sentences.getOrNull(place - 1)?.also { place-- }
    }

    /** Speaks at once, except for the sentence [holdAt], which goes on until it is stopped. */
    private class Engine(var holdAt: String? = null, var result: (String) -> SpeechResult = { SpeechResult.Spoken }) : SpeechEngine {
        val said = ArrayList<String>()
        var speaking = 0
        var holding = CompletableDeferred<Unit>()
        override suspend fun prepare(): SpeechProblem? = null
        override suspend fun voices(language: String?) = emptyList<SpeechVoice>()
        override fun configure(voice: String?, language: String?, rate: Float, volume: Float) = Unit
        override suspend fun speak(text: String): SpeechResult {
            assertEquals("two at once", 0, speaking++)
            said += text
            try {
                if (text == holdAt) {
                    holding.complete(Unit)
                    awaitCancellation()
                }
                delay(1)
            } finally {
                speaking--
            }
            return result(text)
        }
        override fun close() = Unit
    }

    private fun test(work: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(10_000, work) }

    private suspend fun SentenceFlow.await(status: Status) = state.first { it.status == status }

    @Test
    fun readsToTheEnd() = test {
        val engine = Engine()
        val flow = SentenceFlow(this, engine, Book("a", " ", "b", "c"))
        flow.play()
        assertTrue(flow.await(Status.STOPPED).isAtEnd)
        assertEquals(listOf("a", "b", "c"), engine.said)
    }

    @Test
    fun aMissingEndDoesNotHoldItUp() = test {
        val engine = Engine { SpeechResult.Stalled }
        val flow = SentenceFlow(this, engine, Book("a", "b"))
        flow.play()
        flow.await(Status.STOPPED)
        assertEquals(listOf("a", "b"), engine.said)
    }

    @Test
    fun afterAPauseTheSentenceIsReadAgain() = test {
        val engine = Engine(holdAt = "b")
        val flow = SentenceFlow(this, engine, Book("a", "b", "c"))
        flow.play()
        engine.holding.await()
        flow.pause()
        assertEquals(Status.PAUSED, flow.state.value.status)
        delay(20)
        assertEquals(0, engine.speaking)
        engine.holdAt = null
        flow.play()
        flow.await(Status.STOPPED)
        assertEquals(listOf("a", "b", "b", "c"), engine.said)
    }

    @Test
    fun aProblemPausesAndKeepsThePlace() = test {
        val engine = Engine { if (it == "b") SpeechResult.Failed(SpeechProblem.NO_VOICE) else SpeechResult.Spoken }
        val book = Book("a", "b", "c")
        val flow = SentenceFlow(this, engine, book)
        flow.play()
        assertEquals(SpeechProblem.NO_VOICE, flow.await(Status.PAUSED).problem)
        assertEquals(1, book.place)
    }

    @Test
    fun quickPressesAllCount() = test {
        val engine = Engine(holdAt = "a")
        val book = Book("a", "b", "c", "d", "e")
        val flow = SentenceFlow(this, engine, book)
        flow.play()
        engine.holding.await()
        repeat(3) { flow.next() }
        flow.await(Status.STOPPED)
        assertEquals(listOf("a", "d", "e"), engine.said)

        repeat(2) { flow.previous() }
        delay(20)
        assertEquals("only moves while it doesn't read", listOf("a", "d", "e"), engine.said)
        assertEquals(2, book.place)
        assertFalse(flow.state.value.isAtEnd)
    }

    @Test
    fun theTextCanBeChangedButNotHeldUp() = test {
        val engine = Engine()
        val flow = SentenceFlow(this, engine, Book("a", "slow", "broken")) {
            when (it) {
                "slow" -> awaitCancellation()
                "broken" -> error("extension failed")
                else -> it.uppercase()
            }
        }
        flow.play()
        flow.await(Status.STOPPED)
        assertEquals(listOf("A", "slow", "broken"), engine.said)
    }
}
