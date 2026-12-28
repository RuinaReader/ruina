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

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException

/** Where the sentences come from: the reader, which marks each of them and turns the page. Null: there are no more. */
interface SentenceSource {
    suspend fun current(): String?
    suspend fun next(): String?
    suspend fun previous(): String?
}

data class SentenceFlowState(
    val status: Status = Status.STOPPED,
    /** Why it has paused by itself, or null. */
    val problem: SpeechProblem? = null,
    /** It has stopped because there is nothing left to read. */
    val isAtEnd: Boolean = false,
) {
    enum class Status { STOPPED, PLAYING, PAUSED }
}

/**
 * Reads one sentence after the other. The next one is only sent when the last has ended; sending it earlier gains nothing.
 *
 * To be used on one thread, and [scope] has to run on the same one.
 *
 * @param change what is spoken instead of a sentence: pronunciation, extensions. If it takes too long the sentence stays as it is.
 */
class SentenceFlow(
    private val scope: CoroutineScope,
    private val engine: SpeechEngine,
    private val sentences: SentenceSource,
    private val change: suspend (String) -> String = { it },
) {
    private var job: Job? = null
    private val turn = Mutex()

    /** Sentences still to go, forwards or backwards. Kept apart from the job, so that quick presses all count. */
    private var steps = 0

    private val _state = MutableStateFlow(SentenceFlowState())
    val state: StateFlow<SentenceFlowState> = _state.asStateFlow()

    /** Begins, or goes on with the beginning of the sentence at which it was paused. */
    fun play() {
        if (_state.value.status != SentenceFlowState.Status.PLAYING) start { sentences.current() }
    }

    fun pause() {
        if (_state.value.status == SentenceFlowState.Status.PLAYING) end(SentenceFlowState.Status.PAUSED)
    }

    fun stop() = end(SentenceFlowState.Status.STOPPED)

    fun next() = move(1)

    fun previous() = move(-1)

    private fun move(step: Int) {
        steps += step
        if (_state.value.status == SentenceFlowState.Status.PLAYING) {
            start { takeSteps(); sentences.current() }
        } else {
            _state.value = SentenceFlowState(_state.value.status)
            replace { takeSteps() }
        }
    }

    /** At the first and the last sentence there is nowhere to go, so the present one stays. */
    private suspend fun takeSteps() = withContext(NonCancellable) {
        while (steps != 0) {
            val isForward = steps > 0
            steps += if (isForward) -1 else 1
            if ((if (isForward) sentences.next() else sentences.previous()) == null) steps = 0
        }
    }

    private fun end(status: SentenceFlowState.Status) {
        _state.value = SentenceFlowState(status)
        replace {}
    }

    private fun start(first: suspend () -> String?) {
        _state.value = SentenceFlowState(SentenceFlowState.Status.PLAYING)
        replace {
            var sentence = first()
            while (sentence != null) {
                val problem = say(sentence)
                if (problem != null) {
                    _state.value = SentenceFlowState(SentenceFlowState.Status.PAUSED, problem)
                    return@replace
                }
                sentence = sentences.next()
            }
            _state.value = SentenceFlowState(SentenceFlowState.Status.STOPPED, isAtEnd = true)
        }
    }

    private suspend fun say(sentence: String): SpeechProblem? {
        val text = try {
            withTimeoutOrNull(CHANGE_MILLIS) { change(sentence) } ?: sentence
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            sentence
        }
        if (text.isBlank()) return null
        return (engine.speak(text) as? SpeechResult.Failed)?.problem
    }

    /** One thing at a time: the last one has to be silent before the next begins. */
    private fun replace(work: suspend () -> Unit) {
        job?.cancel()
        job = scope.launch { turn.withLock { work() } }
    }

    private companion object {
        const val CHANGE_MILLIS = 1_500L
    }
}
