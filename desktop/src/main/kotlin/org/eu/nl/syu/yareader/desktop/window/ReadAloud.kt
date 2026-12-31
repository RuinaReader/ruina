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

package org.eu.nl.syu.yareader.desktop.window

import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.desktop.DesktopProgram
import org.eu.nl.syu.yareader.desktop.sound.DesktopSpeech
import org.eu.nl.syu.yareader.desktop.sound.SPEECH_RATE_RANGE
import org.eu.nl.syu.yareader.desktop.sound.SoundTurns
import org.eu.nl.syu.yareader.playback.MediaCommand
import org.eu.nl.syu.yareader.playback.NowPlaying
import org.eu.nl.syu.yareader.reader.ReaderSession
import org.eu.nl.syu.yareader.reader.ReaderTtsUiState
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.tts.BookSentences
import org.eu.nl.syu.yareader.tts.SentenceFlow
import org.eu.nl.syu.yareader.tts.SentenceFlowState
import org.eu.nl.syu.yareader.tts.SpeechProblem
import org.eu.nl.syu.yareader.ui.components.MessageDialog
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel

/** Reads the open book aloud while its panel is there. For the thread of the window. */
internal class ReadAloud(
    private val program: DesktopProgram,
    private val session: ReaderSession,
    private val model: ReaderViewModel,
    /** That of the open book */
    private val scope: CoroutineScope,
    private val changeSettings: (SRProperties) -> Unit
) : SoundTurns.Player {
    private val speech = program.speech
    private val extensions get() = program.extensions
    private var flow: SentenceFlow? = null
    private var sentences: BookSentences? = null
    private val jobs = ArrayList<Job>()
    private var cover: File? = null

    val isActive get() = flow != null

    /** Where the sentence begins that is read */
    val place get() = sentences?.place
    private var isStarting = false
    private var rate = speech.rate
    private var volume = speech.volume

    val state get() = ReaderTtsUiState(isActive, isPlaying, volume, 100, rate, SPEECH_RATE_RANGE)
    private val isPlaying get() = flow?.state?.value?.status == SentenceFlowState.Status.PLAYING

    fun start() {
        if (isActive || isStarting || !session.isOpen) return
        isStarting = true
        scope.launch {
            try {
                configure()
                val notice = launch {
                    delay(NOTICE_MILLIS)
                    program.services.showMessage(textOf(Res.string.initializing_TTS_))
                }
                val problem = speech.engine.prepare()
                notice.cancel()
                if (problem != null) tell(problem) else begin()
            } finally {
                isStarting = false
            }
        }
    }

    private suspend fun begin() {
        session.setScrolled(true)
        extensions.prepareSpeech()
        val sentences = BookSentences(session)
        this.sentences = sentences
        sentences.current()
        cover = saveCover()
        val flow = SentenceFlow(scope, speech.engine, sentences) { speech.pronounce(extensions.changeSpeech(it)) }
        this.flow = flow
        jobs += scope.launch { flow.state.collect(::show) }
        jobs += scope.launch {
            speech.engine.advice.collect {
                if (it == null) return@collect
                program.services.showMessage(textOf(Res.string.speech_needs_pipewire))
                speech.engine.dismissAdvice()
            }
        }
        model.requestTtsOpen()
    }

    private fun show(state: SentenceFlowState) {
        model.isReadingAloud.value = isPlaying
        session.clock.isAloud = isPlaying
        state.problem?.let(::tell)
        val book = session.book ?: return
        program.sound.show(
            this,
            NowPlaying(
                id = "book ${book.fileInfo.pathNameWA}", title = book.title ?: book.fileInfo.fileName.orEmpty(), artist = book.authors?.joinToString(", "),
                cover = cover?.path, isPlaying = isPlaying, speed = rate
            )
        )
    }

    private fun tell(problem: SpeechProblem) {
        val dialog = MessageDialog(textOf(Res.string.read_aloud), DesktopSpeech.textOf(problem))
        dialog.setButton(MessageDialog.StandardButtons.Close)
        dialog.showDialog()
    }

    /** For the player of the desktop. A name that wasn't there before: it keeps pictures by their names. */
    private suspend fun saveCover(): File? = BackgroundThread.await {
        val picture = session.document.getBookCoverData() ?: return@await null
        try {
            File.createTempFile("cover", null, program.folders.temporary).apply { writeBytes(picture) }
        } catch (e: IOException) {
            log.error("cannot save the cover", e)
            null
        }
    }

    fun playOrPause() {
        val flow = flow ?: return
        if (isPlaying) flow.pause() else flow.play()
    }

    fun next() {
        flow?.next()
    }

    fun previous() {
        flow?.previous()
    }

    fun useRate(value: Float) {
        rate = value
        flow?.state?.value?.let(::show)
        saveSoon()
    }

    fun useVolume(value: Int) {
        volume = value
        saveSoon()
    }

    fun useSettings() {
        if (isActive) configure()
    }

    private fun configure() {
        if (saving?.isActive != true) {
            rate = speech.rate
            volume = speech.volume
        }
        speech.configure(session.book?.language, rate, volume)
    }

    private var saving: Job? = null

    /** The slider is still moving. */
    private fun saveSoon() {
        speech.configure(session.book?.language, rate, volume)
        saving?.cancel()
        saving = scope.launch {
            delay(SAVE_MILLIS)
            save()
        }
    }

    private fun save() {
        saving = null
        changeSettings(SRProperties().apply {
            setProperty(PropNames.App.TTS_SPEED, "%.2f".format(Locale.ROOT, rate))
            setProperty(PropNames.App.TTS_VOLUME, volume.toString())
        })
    }

    override fun pause() {
        flow?.pause()
    }

    override fun onCommand(command: MediaCommand) {
        when (command) {
            MediaCommand.Play -> flow?.play()
            MediaCommand.Pause -> pause()
            MediaCommand.Toggle -> playOrPause()
            MediaCommand.Next -> next()
            MediaCommand.Previous -> previous()
            MediaCommand.Stop -> pause()
            is MediaCommand.SetSpeed -> useRate(command.speed.coerceIn(SPEECH_RATE_RANGE))
            is MediaCommand.SeekBy, is MediaCommand.SeekTo, MediaCommand.ShowApp -> Unit
        }
    }

    /** The panel was closed. */
    fun stop() {
        if (!isActive) return
        close()
        session.setScrolled(false)
        session.selection.clear()
        session.save()
    }

    /** The book is closed. */
    fun close() {
        if (saving != null) save()
        flow?.stop()
        flow = null
        sentences = null
        jobs.forEach { it.cancel() }
        jobs.clear()
        model.isReadingAloud.value = false
        session.clock.isAloud = false
        program.sound.leave(this)
        cover?.delete()
        cover = null
    }

    private companion object {
        val log = SRLog.create("read aloud")
        const val NOTICE_MILLIS = 700L
        const val SAVE_MILLIS = 500L
    }
}
