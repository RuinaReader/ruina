package org.eu.nl.syu.yareader.ui.screens.audiobooks

import kotlinx.serialization.Serializable

@Serializable
data object AudiobooksRoute

@Serializable
data class AudiobookOverviewRoute(val bookId: Long)

@Serializable
data class AudiobookInfoRoute(val bookId: Long)

@Deprecated("Use AudiobookOverviewRoute")
@Serializable
data class AudiobookChaptersRoute(val bookId: Long)

@Serializable
data class AudioPlayerRoute(val bookId: Long, val chapterIndex: Int? = null)
