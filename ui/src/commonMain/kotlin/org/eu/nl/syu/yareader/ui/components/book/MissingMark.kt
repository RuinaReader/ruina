/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.ui.theme.PrintedText
import kotlin.random.Random

/** How much is left to see of a cover when the file of the book is gone. */
const val MISSING_COVER_ALPHA = .38f

/**
 * A question mark on the cover of a book whose file can't be found. Now and then it blinks and looks
 * around. In between nothing is drawn, so a shelf full of them costs nothing.
 */
@Stable
class MissingMark(private val text: PrintedText, private val disc: Color, private val ink: Color) {
    // Only drawn on one thread
    private var sign: TextLayoutResult? = null
    private var signSize = 0f
    private val open = Animatable(1f)
    private val tilt = Animatable(0f)

    suspend fun live() {
        while (true) {
            // Each at its own time
            delay(Random.nextLong(1500, 5500))
            repeat(Random.nextInt(1, 3)) { blink() }
            if (Random.nextInt(3) == 0) {
                val side = if (Random.nextBoolean()) 1 else -1
                tilt.animateTo(16f * side, tween(260, easing = FastOutSlowInEasing))
                delay(420)
                blink()
                tilt.animateTo(0f, spring(dampingRatio = .38f, stiffness = 260f))
            }
        }
    }

    private suspend fun blink() {
        open.animateTo(.08f, tween(80))
        open.animateTo(1f, tween(130))
    }

    fun draw(scope: DrawScope, center: Offset, radius: Float) = with(scope) {
        drawCircle(Color.Black, radius, center + Offset(0f, 2.dp.toPx()), alpha = .22f)
        drawCircle(disc, radius, center)
        val letter = radius * 1.5f
        val sign = sign?.takeIf { signSize == letter } ?: text.layout("?", ink, letter).also {
            sign = it
            signSize = letter
        }
        rotate(tilt.value, center) {
            scale(1f, open.value, center) {
                drawText(sign, topLeft = Offset(center.x - sign.size.width / 2f, center.y + radius * .53f - sign.firstBaseline))
            }
        }
    }
}

/** @return null if the book is where it should be. */
@Composable
fun rememberMissingMark(isMissing: Boolean): MissingMark? {
    if (!isMissing) return null
    val disc = MaterialTheme.colorScheme.surfaceContainerHighest
    val ink = MaterialTheme.colorScheme.primary
    val mark = remember(disc, ink) { MissingMark(AppServices.current.printedText, disc, ink) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(mark, lifecycle) {
        if (!AppServices.current.areAnimationsOn) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { mark.live() }
    }
    return mark
}
