/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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