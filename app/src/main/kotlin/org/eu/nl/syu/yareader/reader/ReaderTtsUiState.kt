package org.eu.nl.syu.yareader.reader

data class ReaderTtsUiState(
    val isActive: Boolean = false,
    val isSpeaking: Boolean = false,
    val volume: Int = 0,
    val maxVolume: Int = 100,
    val speechRate: Float = 1.0f
)
