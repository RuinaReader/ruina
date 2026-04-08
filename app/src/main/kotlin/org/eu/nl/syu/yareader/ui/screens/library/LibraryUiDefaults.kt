package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max

object LibraryUiDefaults {
    const val BOOK_COVER_ASPECT_RATIO = 2f / 3f
    const val COVER_WARMUP_MAX_ITEMS = 24

    val RECENT_COVER_HEIGHT: Dp = 90.dp
    val CATALOG_COVER_HEIGHT: Dp = 96.dp
    val BOOK_INFO_COVER_HEIGHT: Dp = 140.dp
    val BOOK_OVERVIEW_COVER_HEIGHT: Dp = 280.dp

    fun coverRequestSizePx(density: Density, coverHeight: Dp): Pair<Int, Int> {
        val heightPx = with(density) { coverHeight.roundToPx() }
        val widthPx = max(1, (heightPx * BOOK_COVER_ASPECT_RATIO).toInt())
        return Pair(widthPx, max(1, heightPx))
    }
}
