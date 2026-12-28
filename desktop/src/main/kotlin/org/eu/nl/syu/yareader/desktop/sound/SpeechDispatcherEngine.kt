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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.eu.nl.syu.yareader.tts.SpeechEngine
import org.eu.nl.syu.yareader.tts.SpeechPace
import org.eu.nl.syu.yareader.tts.SpeechProblem
import org.eu.nl.syu.yareader.tts.SpeechResult
import org.eu.nl.syu.yareader.tts.SpeechVoice
import org.eu.nl.syu.yareader.tts.bestSpeechLanguage
import java.io.IOException
import kotlin.math.roundToInt

/**
 * Speaks with speech-dispatcher, the usual speech service of Linux desktops.
 *
 * With some sound outputs the service loses the end of a sentence now and then, and then everything after it waits. So each
 * sentence has a time limit. When it passes, the app frees the service, goes on, and changes to a service of its own
 * ([OwnSpeechService]). What worked better is remembered, so that this happens only once.
 */
class SpeechDispatcherEngine internal constructor(
    service: SpeechService,
    private val memory: SpeechMemory,
    private val programs: SpeechPrograms,
    private val beginMillis: Long = 20_000,
) : SpeechEngine {
    constructor(service: SpeechService, memory: SpeechMemory) : this(service, memory, SpeechPrograms())

    /** The setting. Counts from the next sentence on. */
    @Volatile
    var service: SpeechService = service

    private val _advice = MutableStateFlow<SpeechAdvice?>(null)

    /** Something the user should be told, once for each version of speech-dispatcher. */
    val advice: StateFlow<SpeechAdvice?> = _advice.asStateFlow()

    private data class Settings(val voice: String?, val language: String?, val rate: Float, val volume: Float)

    @Volatile
    private var wanted = Settings(null, null, 1f, 1f)

    private enum class Route {
        SYSTEM, OWN,

        /** The system's although it loses ends, because an own one isn't possible. */
        ONLY_SYSTEM,
    }

    private class Session(val connection: SsipConnection, val service: SpeechService, val route: Route, val voices: List<Voice>) {
        var applied: Settings? = null
    }

    private class Voice(val name: String, val language: String, val variant: String) {
        val id get() = "$language/$name"
        val isMain get() = variant.isEmpty() || variant == "none"
    }

    private enum class Outcome { ENDED, INTERRUPTED, TOO_LATE, NOT_HEARD }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** One sentence at a time. */
    private val speaking = Mutex()

    /** Guards what follows. */
    private val connecting = Mutex()
    @Volatile
    private var session: Session? = null

    @Volatile
    private var own: OwnSpeechService? = null
    private var version: String? = null

    /** What the automatic choice has come to. */
    @Volatile
    private var route: Route? = null

    @Volatile
    private var isClosed = false

    // Only while speaking
    private val pace = SpeechPace()
    private var isOwnProven = false
    private var ownStalls = 0

    /** The system's service has lost an end, so waiting long for the next one isn't worth it. */
    private var isSystemUnreliable = false

    override suspend fun prepare(): SpeechProblem? = try {
        session()
        null
    } catch (e: SpeechException) {
        e.problem
    }

    override suspend fun voices(language: String?): List<SpeechVoice> {
        val all = try {
            session().voices
        } catch (_: SpeechException) {
            return emptyList()
        }
        val chosen = if (language == null) {
            // Some kinds of voices have no main one, so all of them are shown
            all.groupBy { it.language }.values.flatMap { voices -> voices.filter { it.isMain }.ifEmpty { voices } }
        } else {
            val best = bestSpeechLanguage(language, all.map { it.language }.distinct())?.substringBefore('-')
            all.filter { it.language.substringBefore('-') == best }
        }
        return chosen.map { SpeechVoice(it.id, it.name, it.language) }.distinctBy { it.id }.sortedWith(compareBy({ it.language }, { it.name }))
    }

    override fun configure(voice: String?, language: String?, rate: Float, volume: Float) {
        wanted = Settings(voice, language, rate, volume)
    }

    override suspend fun speak(text: String): SpeechResult = speaking.withLock {
        var losses = 0
        var interruptions = 0
        while (true) {
            val session = try {
                session()
            } catch (e: SpeechException) {
                return SpeechResult.Failed(e.problem)
            }
            val isAutomatic = session.service == SpeechService.AUTOMATIC
            val outcome = try {
                say(session, text)
            } catch (_: IOException) {
                disconnect(session)
                if (++losses < 2) continue
                if (session.route == Route.OWN && isAutomatic) {
                    giveUpOwn()
                    losses = 0
                    continue
                }
                return SpeechResult.Failed(SpeechProblem.NOT_WORKING)
            }
            when (outcome) {
                Outcome.ENDED -> {
                    if (session.route == Route.OWN && !isOwnProven) {
                        isOwnProven = true
                        if (isAutomatic) remember(isOwnBetter = true)
                    }
                    return SpeechResult.Spoken
                }
                // Another program, such as a screen reader, had something more important to say
                Outcome.INTERRUPTED -> if (++interruptions > 1) return SpeechResult.Spoken
                Outcome.TOO_LATE, Outcome.NOT_HEARD -> {
                    // If a new service never ends its first sentence, that has most likely not been heard either
                    val isHeard = outcome == Outcome.TOO_LATE && (session.route != Route.OWN || isOwnProven)
                    var isWorthRepeating = false
                    if (session.route != Route.OWN) isSystemUnreliable = true
                    if (isAutomatic && session.route == Route.OWN) {
                        if (!isHeard || ++ownStalls >= OWN_STALLS_ALLOWED) giveUpOwn()
                        isWorthRepeating = true
                    } else if (isAutomatic && session.route == Route.SYSTEM) {
                        disconnect(session)
                        route = Route.OWN
                        // Already now, while the reader turns to the next sentence
                        scope.launch { prepare() }
                        isWorthRepeating = true
                    }
                    if (isHeard) return SpeechResult.Stalled
                    if (!isWorthRepeating) {
                        disconnect(session, alsoOwn = true)
                        return SpeechResult.Failed(SpeechProblem.NOT_WORKING)
                    }
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("never gets here")
    }

    /** Speaks [text] once. Whatever happens, it is silent afterwards. */
    private suspend fun say(session: Session, text: String): Outcome {
        val settings = wanted
        currentCoroutineContext().ensureActive()
        apply(session, settings)
        val connection = session.connection
        while (connection.events.tryReceive().isSuccess) Unit

        val voice = "${settings.voice}|${settings.language}"
        val rate = SpeechSpeed.effective(settings.rate)
        val limit = pace.limitMillis(voice, text, rate, isUnreliable = isSystemUnreliable && session.route != Route.OWN)
        var message: Long? = null
        var isSent = false
        var isOver = false
        try {
            isSent = true
            // Not returned but stored, because a value returned to a cancelled coroutine is lost
            withContext(NonCancellable) { message = connection.speak(text) }
            var begin = 0L
            suspend fun await(millis: Long, vararg types: SsipEvent.Type): SsipEvent? = withTimeoutOrNull(millis) {
                while (true) {
                    val event = connection.events.receiveCatching().getOrNull() ?: throw IOException("the speech service has gone")
                    if (event.type == SsipEvent.Type.NO_SOUND || event.message == message && event.type in types) return@withTimeoutOrNull event
                }
                @Suppress("UNREACHABLE_CODE")
                null
            }
            var event = await(beginMillis, SsipEvent.Type.BEGIN, SsipEvent.Type.END, SsipEvent.Type.CANCELED)
            if (event?.type == SsipEvent.Type.BEGIN) {
                begin = event.nanos
                event = await(limit, SsipEvent.Type.END, SsipEvent.Type.CANCELED)
            }
            isOver = event != null && event.type != SsipEvent.Type.NO_SOUND
            return when (event?.type) {
                SsipEvent.Type.END -> {
                    if (begin != 0L) pace.record(voice, text, rate, (event.nanos - begin) / 1_000_000)
                    Outcome.ENDED
                }
                SsipEvent.Type.CANCELED -> Outcome.INTERRUPTED
                SsipEvent.Type.NO_SOUND -> Outcome.NOT_HEARD
                else -> if (begin == 0L) Outcome.NOT_HEARD else Outcome.TOO_LATE
            }
        } finally {
            if (isSent && !isOver && connection.isOpen) withContext(NonCancellable) { silence(connection, message) }
        }
    }

    /** Never PAUSE: with it the sound goes on for seconds, and the sentence is reported as finished. */
    private suspend fun silence(connection: SsipConnection, message: Long?) {
        try {
            connection.send("STOP self")
            withTimeoutOrNull(1_000) {
                while (true) {
                    val event = connection.events.receiveCatching().getOrNull() ?: break
                    val isEnd = event.type == SsipEvent.Type.END || event.type == SsipEvent.Type.CANCELED
                    if (isEnd && (message == null || event.message == message)) break
                }
            }
        } catch (_: IOException) {
            // The connection is gone, and with it the sound
        }
    }

    private suspend fun apply(session: Session, settings: Settings) {
        val old = session.applied
        if (old == settings) return
        val connection = session.connection
        if (old?.voice != settings.voice || old?.language != settings.language) {
            val language = settings.voice?.substringBefore('/')
                ?: settings.language?.let { wanted -> bestSpeechLanguage(wanted, session.voices.map { it.language }.distinct()) }
            if (language != null) connection.set("LANGUAGE $language")
            if (settings.voice != null) connection.set("SYNTHESIS_VOICE ${settings.voice.substringAfter('/')}")
        }
        connection.set("RATE ${SpeechSpeed.toService(settings.rate)}")
        // Above 0 the sound is distorted
        connection.set("VOLUME ${((settings.volume.coerceIn(0f, 1f) - 1) * 100).roundToInt()}")
        session.applied = settings
    }

    /** A voice or language can be set but not unset, so for that a new connection is needed. */
    private fun Session.fits(settings: Settings): Boolean {
        val old = applied ?: return true
        return !(old.voice != null && settings.voice == null || old.language != null && settings.language == null)
    }

    /** @throws SpeechException if there is no service, or it has no voice. */
    private suspend fun session(): Session = connecting.withLock {
        // Not to be cancelled halfway, or a service that has just been started would be forgotten
        withContext(NonCancellable + Dispatchers.IO) { openSession() }
    }

    private suspend fun openSession(): Session {
        if (isClosed) throw SpeechException(SpeechProblem.NOT_WORKING)
        val service = service
        val now = session
        if (now != null && now.connection.isOpen && now.service == service && now.fits(wanted)) return now
        now?.connection?.close()
        session = null
        val route = when (service) {
            SpeechService.SYSTEM -> Route.SYSTEM
            SpeechService.OWN -> Route.OWN
            SpeechService.AUTOMATIC -> route ?: remembered().also { route = it }
        }
        if (route != Route.OWN) stopOwn()
        val next = try {
            connect(service, route)
        } catch (e: SpeechException) {
            if (route != Route.OWN || service != SpeechService.AUTOMATIC) throw e
            // Here and not in giveUpOwn, which needs the lock
            stopOwn()
            this.route = Route.ONLY_SYSTEM
            // Only if the system's service is any better
            connect(service, Route.ONLY_SYSTEM).also { remember(isOwnBetter = false) }
        }
        session = next
        if (isClosed) {
            next.connection.close()
            stopOwn()
            throw SpeechException(SpeechProblem.NOT_WORKING)
        }
        return next
    }

    private suspend fun connect(service: SpeechService, route: Route): Session {
        val connection = if (route == Route.OWN) {
            val own = own?.takeIf { it.isRunning } ?: run {
                stopOwn()
                OwnSpeechService.start(programs).also { own = it }
            }
            own.connect(programs).also { connection ->
                own.onNoSound = { connection.events.trySend(SsipEvent(SsipEvent.Type.NO_SOUND, -1)) }
                if (own.hasNoSound) own.onNoSound()
            }
        } else {
            programs.connectToSystem()
        }
        try {
            connection.set("CLIENT_NAME ruina:ruina:main")
            for (event in listOf("BEGIN", "END", "CANCEL")) connection.set("NOTIFICATION $event on")
            // With the usual priority a new sentence would cut off the last
            connection.set("PRIORITY message")
            val voices = connection.list("SYNTHESIS_VOICES")?.map { line ->
                val fields = line.split('\t')
                Voice(fields[0], fields.getOrElse(1) { "" }, fields.getOrElse(2) { "" })
            }
            // Without any voice there is a last one, "dummy", which reads an error message aloud
            val isUsable = when {
                voices == null -> true
                voices.isEmpty() -> !connection.list("OUTPUT_MODULES").isNullOrEmpty()
                else -> voices.any { it.name != "dummy" }
            }
            if (!isUsable) throw SpeechException(SpeechProblem.NO_VOICE)
            return Session(connection, service, route, voices.orEmpty())
        } catch (e: IOException) {
            connection.close()
            throw SpeechException(SpeechProblem.NOT_WORKING, e)
        } catch (e: Throwable) {
            connection.close()
            throw e
        }
    }

    private suspend fun disconnect(old: Session, alsoOwn: Boolean = false) = connecting.withLock {
        old.connection.close()
        if (session === old) session = null
        if (alsoOwn) withContext(NonCancellable + Dispatchers.IO) { stopOwn() }
    }

    private suspend fun giveUpOwn() = connecting.withLock {
        withContext(NonCancellable + Dispatchers.IO) {
            session?.connection?.close()
            session = null
            route = Route.ONLY_SYSTEM
            stopOwn()
            remember(isOwnBetter = false)
        }
    }

    private fun stopOwn() {
        own?.close()
        own = null
    }

    /** What this version of speech-dispatcher did the last time. */
    private suspend fun remembered(): Route {
        val experience = memory.experience ?: return Route.SYSTEM
        if (experience.version != version()) return Route.SYSTEM
        if (experience.isOwnBetter) return Route.OWN
        isSystemUnreliable = true
        return Route.ONLY_SYSTEM
    }

    private suspend fun remember(isOwnBetter: Boolean) = withContext(Dispatchers.IO) {
        val now = SpeechExperience(version() ?: return@withContext, isOwnBetter)
        if (memory.experience == now) return@withContext
        memory.experience = now
        if (!isOwnBetter) _advice.value = SpeechAdvice.USE_PIPEWIRE
    }

    private suspend fun version(): String? = version ?: programs.version()?.also { version = it }

    /** The user has seen the advice. */
    fun dismissAdvice() {
        _advice.value = null
    }

    /** Also ends the app's own service. Has to be called before the app ends. */
    override fun close() {
        isClosed = true
        scope.cancel()
        session?.connection?.close()
        stopOwn()
    }

    private companion object {
        /** One late end in hours of reading is no reason to give up a service that works. */
        const val OWN_STALLS_ALLOWED = 3
    }
}
