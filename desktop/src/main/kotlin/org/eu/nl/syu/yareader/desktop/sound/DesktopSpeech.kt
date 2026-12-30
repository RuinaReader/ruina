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

import java.io.File
import java.io.IOException
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.desktop.platform.XdgFolders
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.PropNames.App
import org.eu.nl.syu.yareader.tts.PronunciationDictionary
import org.eu.nl.syu.yareader.tts.SpeechProblem
import org.eu.nl.syu.yareader.tts.bestSpeechLanguage
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf

/** The voice of the program, as it is set. Nothing is started before somebody wants to hear or choose it. */
class DesktopSpeech(folders: XdgFolders, private val settings: KeyValueStore) : AutoCloseable {
    /** Other ones for tests, before the first use. */
    internal var programs = SpeechPrograms()

    private val started = lazy { SpeechDispatcherEngine(service, SpeechMemoryFile(File(folders.state, "speech-service").toPath()), programs) }
    val engine: SpeechDispatcherEngine by started

    /** A copy of the file that the user has chosen last. */
    private val dictionary = File(folders.data, "pronunciations.txt")

    @Volatile
    private var words: Map<String, String> = read(dictionary)

    private val service get() = SpeechService.entries.find { it.name == settings.getString(App.TTS_SERVICE) } ?: SpeechService.AUTOMATIC

    val rate: Float get() = (settings.getString(App.TTS_SPEED)?.toFloatOrNull() ?: 1f).coerceIn(SPEECH_RATE_RANGE)

    /** In percent. */
    val volume: Int get() = settings.getString(App.TTS_VOLUME)?.toIntOrNull()?.coerceIn(0, 100) ?: 100

    /** Uses the settings from the next sentence on. */
    fun configure(bookLanguage: String?, rate: Float = this.rate, volume: Int = this.volume) {
        val ofBook = bookLanguage?.takeIf { it.isNotBlank() && settings.getString(App.TTS_USE_DOC_LANG) != "0" }
        val language = ofBook ?: settings.getString(App.TTS_FORCE_LANGUAGE)?.ifEmpty { null }
        // An English voice reads a Russian book as nothing but noise
        val voice = settings.getString(App.TTS_VOICE)?.ifEmpty { null }
            ?.takeIf { language == null || bestSpeechLanguage(language, listOf(it.substringBefore('/'))) != null }
        engine.service = service
        engine.configure(voice, language, rate, volume / 100f)
    }

    fun pronounce(sentence: String): String =
        if (settings.getString(App.TTS_USE_DICTIONARY) == "0" || words.isEmpty()) sentence else PronunciationDictionary.replace(sentence, words)

    /** @return false if there is nothing in it that can be used. Then the last one stays */
    fun importDictionary(file: File): Boolean {
        val new = read(file).ifEmpty { return false }
        return try {
            val next = File(dictionary.path + ".new")
            file.copyTo(next, overwrite = true)
            if (!next.renameTo(dictionary)) throw IOException("cannot replace the old one")
            words = new
            true
        } catch (e: IOException) {
            log.error("cannot keep the dictionary", e)
            false
        }
    }

    private fun read(file: File): Map<String, String> = try {
        if (file.isFile) file.bufferedReader().use(PronunciationDictionary::read) else emptyMap()
    } catch (e: IOException) {
        log.error("cannot read the dictionary '$file'", e)
        emptyMap()
    }

    override fun close() {
        if (started.isInitialized()) engine.close()
    }

    companion object {
        private val log = SRLog.create("speech")

        fun textOf(problem: SpeechProblem): String = textOf(
            when (problem) {
                SpeechProblem.NOT_INSTALLED -> Res.string.speech_not_installed
                SpeechProblem.NOT_ALLOWED -> Res.string.speech_not_allowed
                SpeechProblem.SWITCHED_OFF -> Res.string.speech_switched_off
                SpeechProblem.NO_VOICE -> Res.string.speech_no_voice
                SpeechProblem.NOT_WORKING -> Res.string.speech_not_working
            }
        )
    }
}
