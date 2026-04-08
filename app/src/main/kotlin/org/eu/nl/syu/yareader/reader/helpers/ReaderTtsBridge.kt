package org.eu.nl.syu.yareader.reader.helpers

import org.eu.nl.syu.yareader.reader.ReaderTtsUiState

internal class ReaderTtsBridge(
    private val snapshotProvider: () -> ReaderTtsUiState,
    private val playPauseAction: () -> Unit,
    private val prevSentenceAction: () -> Unit,
    private val nextSentenceAction: () -> Unit,
    private val setVolumeAction: (Int) -> Unit,
    private val setSpeechRateAction: (Float) -> Unit,
    private val stopAndCloseAction: () -> Unit,
    private val openOptionsAction: () -> Unit,
) {
    fun getSnapshot(): ReaderTtsUiState = snapshotProvider()

    fun playPause() = playPauseAction()

    fun prevSentence() = prevSentenceAction()

    fun nextSentence() = nextSentenceAction()

    fun setVolume(volume: Int) = setVolumeAction(volume)

    fun setSpeechRate(speechRate: Float) = setSpeechRateAction(speechRate)

    fun stopAndClose() = stopAndCloseAction()

    fun openOptions() = openOptionsAction()
}