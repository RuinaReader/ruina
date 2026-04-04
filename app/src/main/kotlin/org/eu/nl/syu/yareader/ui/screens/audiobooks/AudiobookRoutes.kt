package org.eu.nl.syu.yareader.ui.screens.audiobooks

import kotlinx.serialization.Serializable

@Serializable
data object AudiobooksRoute

@Serializable
data class AudioPlayerRoute(val bookId: Long)
