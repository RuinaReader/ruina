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

package org.eu.nl.syu.yareader.ui.components.book

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.image.MemoryCache
import org.eu.nl.syu.yareader.ui.components.LocalIncognito
import org.eu.nl.syu.yareader.ui.theme.LocalIsDarkTheme
import org.eu.nl.syu.yareader.ui.theme.gray

/** The papers of the last few books. */
internal object Endpapers {
    private val papers = MemoryCache<Int, ImageBitmap>(4)

    fun clear() = papers.clear()

    fun cached(colors: IntArray): ImageBitmap? = papers[colors.contentHashCode()]

    suspend fun load(colors: IntArray, seed: Float): ImageBitmap = cached(colors) ?: withContext(Dispatchers.Default) {
        MarbledPaper.paint(colors, seed, 800, 616).also { papers[colors.contentHashCode()] = it }
    }
}

/** How far the paper behind a book reaches below the place where it would end without fading. */
val ENDPAPER_TAIL = 44.dp

/** Marbled paper that goes over into the background of the screen. A book in its colors still has to stand out from it. */
@Composable
fun Endpaper(
    colors: IntArray?,
    seed: Float,
    modifier: Modifier = Modifier,
    strength: Float = if (LocalIsDarkTheme.current) .5f else .75f
) {
    val isGray = LocalIncognito.current.let { it.isOn && it.isGray }
    val inks = remember(colors, isGray) { colors?.takeIf { it.isNotEmpty() }?.let { if (isGray) it.gray() else it } }
    val paper by produceState(inks?.let { Endpapers.cached(it) }, inks, seed) {
        value = inks?.let { Endpapers.load(it, seed) }
    }
    val shown = remember { Animatable(if (paper == null) 0f else 1f) }
    LaunchedEffect(paper != null) { if (paper != null) shown.animateTo(1f, tween(600)) }
    val ground = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier.drawWithCache {
            val fade = Brush.verticalGradient(0f to ground.copy(alpha = 0f), .55f to ground.copy(alpha = .25f), 1f to ground)
            onDrawBehind {
                val image = paper ?: return@onDrawBehind
                // Fill the width; what doesn't fit in height is cut off by the crop below
                val scale = max(size.width / image.width, size.height / image.height)
                val part = IntSize((size.width / scale).roundToInt(), (size.height / scale).roundToInt())
                drawImage(
                    image, srcOffset = IntOffset.Zero, srcSize = part,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = strength * shown.value
                )
                drawRect(fade)
            }
        }
    )
}
