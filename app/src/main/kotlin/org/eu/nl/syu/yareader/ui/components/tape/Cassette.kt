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

package org.eu.nl.syu.yareader.ui.components.tape

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.em
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sqrt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.eu.nl.syu.yareader.core.animationsEnabled
import org.eu.nl.syu.yareader.ui.components.book.BookColors
import org.eu.nl.syu.yareader.ui.theme.Literata

/** The width of a cassette to its height. */
internal const val CASSETTE_RATIO = 1.57f

/**
 * A cassette with a book on it. The tape is on the left reel when the book begins and on the right one
 * when it ends, and the reels turn while it plays.
 *
 * @param length how long it is, which every tape says.
 * @param heard how much of the whole book has been heard, from 0 to 1. Only read while drawing.
 */
@Composable
internal fun Cassette(
    look: TapeLook?,
    title: String,
    author: String,
    length: String = "",
    heard: () -> Float,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    // How much tape has run through, in thousandths of the width of the cassette
    val run = remember { mutableFloatStateOf(0f) }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(isPlaying, lifecycle) {
        if (!isPlaying || !animationsEnabled(context)) return@LaunchedEffect
        // Not while the screen is off, which is how one mostly listens
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = SystemClock.uptimeMillis()
            while (true) {
                // It turns slowly, so that this is enough
                delay(FRAME)
                val now = SystemClock.uptimeMillis()
                run.floatValue = (run.floatValue + (now - last) / 1000f * TAPE_SPEED) % (TURN * 40)
                last = now
            }
        }
    }
    val appear = remember { Animatable(if (look == null) 0f else 1f) }
    LaunchedEffect(look != null) { if (look != null) appear.animateTo(1f, tween(320)) }
    val texts = rememberTextMeasurer(4)
    val share by rememberUpdatedState(heard)
    // One doesn't see less than that, and each step means drawing the cassette again
    val wound by remember { derivedStateOf { (share().coerceIn(0f, 1f) * 400).roundToInt() / 400f } }
    val colors = look?.colors ?: BookColors.HOUSE
    // Only the hubs move. All else is kept as a picture, so that turning them costs next to nothing.
    BoxWithConstraints(modifier = modifier.aspectRatio(CASSETTE_RATIO).graphicsLayer { alpha = appear.value }.drawBehind { drawShadow() }) {
        val width = maxWidth
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val shell = Shell(this, colors, look?.marble, texts, title, author, length)
                    onDrawBehind { shell.draw(this, wound) }
                }
        )
        for (isLeft in booleanArrayOf(true, false)) {
            val hub = width * (HUB_SIZE / 1000f)
            Spacer(
                modifier = Modifier
                    .offset(width * ((if (isLeft) LEFT else RIGHT) / 1000f) - hub / 2, width * (MIDDLE / 1000f) - hub / 2)
                    .size(hub)
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        // To the left, as the tape is pulled from one reel to the other: the fuller one turns more slowly
                        rotationZ = -run.floatValue / radius(if (isLeft) 1f - wound else wound) * 180f / PI.toFloat()
                    }
                    .drawBehind { drawHub(Color(colors.accent)) }
            )
        }
    }
}

/** How far the tape reaches on a reel with this [share] of it. It is the same tape, so the areas add up. */
private fun radius(share: Float) = sqrt(HUB * HUB + (FULL * FULL - HUB * HUB) * share)

/** Of the cassette on the desk. */
private fun DrawScope.drawShadow() {
    val u = size.width / 1000f
    drawRoundRect(Color.Black.copy(alpha = .16f), Offset(4f * u, 16f * u), Size(992f * u, size.height), CornerRadius(40f * u))
    drawRoundRect(Color.Black.copy(alpha = .2f), Offset(2f * u, 8f * u), Size(996f * u, size.height), CornerRadius(36f * u))
}

private fun DrawScope.drawHub(mark: Color) {
    val u = size.width / HUB_SIZE
    val at = center
    drawCircle(PAPER, 62f * u, at)
    drawCircle(Color.Black.copy(alpha = .25f), 62f * u, at, style = Stroke(3f * u))
    drawCircle(DARK, 41f * u, at)
    for (i in 0 until 6) rotate(i * 60f, at) { drawRect(PAPER, Offset(at.x - 6f * u, at.y - 43f * u), Size(12f * u, 17f * u)) }
    // One mark, so that one sees it turn
    drawCircle(mark, 6f * u, Offset(at.x, at.y - 52f * u))
}

private const val FRAME = 50L
private const val HUB_SIZE = 130f
private const val LEFT = 290f
private const val RIGHT = 710f
private const val MIDDLE = 318f
private val PAPER = Color(0xFFF7F0DF)
private val DARK = Color(0xFF17120F)
private const val TAPE_SPEED = 150f
private const val TURN = (2 * PI).toFloat() * 1000f
private const val HUB = 105f
private const val FULL = 246f

/** All that stays the same while the tape runs. Lengths are in thousandths of the width. */
private class Shell(
    scope: CacheDrawScope,
    private val colors: BookColors,
    private val marble: ImageBitmap?,
    texts: TextMeasurer,
    title: String,
    author: String,
    length: String
) {
    private val u = scope.size.width / 1000f
    private val height = 1000f / CASSETTE_RATIO
    private val middle = MIDDLE
    private val left = Offset(LEFT * u, middle * u)
    private val right = Offset(RIGHT * u, middle * u)
    private val body = path(0f, 0f, 1000f, height, 34f)
    private val window = path(200f, middle - 92f, 800f, middle + 92f, 92f)
    private val label = Path.combine(PathOperation.Difference, path(56f, 44f, 944f, 494f, 18f), window)
    private val foot = Path().apply {
        moveTo(205f * u, height * u)
        lineTo(236f * u, 536f * u)
        lineTo(764f * u, 536f * u)
        lineTo(795f * u, height * u)
        close()
    }
    private val plastic = Brush.verticalGradient(listOf(Color(colors.ground(.5f, .3f)), Color(colors.ground(.5f, .17f))), endY = height * u)
    private val paper = PAPER
    private val ink = Color(0xFF2B231C)
    private val shine = Brush.linearGradient(
        0f to Color.Transparent, .42f to Color.Transparent, .47f to Color.White.copy(alpha = .2f), .56f to Color.White.copy(alpha = .07f),
        .57f to Color.Transparent, start = Offset(200f * u, 200f * u), end = Offset(800f * u, 440f * u)
    )
    private val titleLines = with(scope) {
        texts.measure(
            title,
            TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = (if (title.length > 34) 40f else 52f).times(u).toSp(), color = ink),
            overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = (690f * u).toInt().coerceAtLeast(1))
        )
    }
    private val authorLine = with(scope) {
        texts.measure(
            author, TextStyle(fontFamily = Literata, fontSize = (32f * u).toSp(), color = ink.copy(alpha = .72f)),
            overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = (690f * u).toInt().coerceAtLeast(1))
        )
    }
    private val small = TextStyle(
        fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = with(scope) { (25f * u).toSp() }, letterSpacing = .14.em, color = ink.copy(alpha = .62f)
    )
    private val brand = texts.measure("YAREADER", small)
    private val lengthText = texts.measure(length.uppercase(), small)
    private val side = with(scope) {
        texts.measure("A", TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = (50f * u).toSp(), color = paper))
    }

    private fun path(left: Float, top: Float, right: Float, bottom: Float, corner: Float) = Path().apply {
        addRoundRect(RoundRect(Rect(left * u, top * u, right * u, bottom * u), CornerRadius(corner * u)))
    }

    fun draw(scope: DrawScope, heard: Float) = with(scope) {
        drawPath(body, plastic)
        val before = radius(1f - heard)
        val after = radius(heard)
        clipPath(body) {
            reelOf(left, before, alpha = .5f)
            reelOf(right, after, alpha = .5f)
        }
        drawPath(foot, Color.Black.copy(alpha = .22f))
        drawPath(foot, Color.White.copy(alpha = .1f), style = Stroke(3f * u))
        for (x in floatArrayOf(330f, 420f, 580f, 670f)) drawCircle(Color.Black.copy(alpha = .5f), 13f * u, Offset(x * u, 592f * u))
        for (x in floatArrayOf(30f, 970f)) for (y in floatArrayOf(30f, height - 30f)) screw(Offset(x * u, y * u))

        clipPath(window) {
            drawRect(DARK)
            reelOf(left, before, alpha = 1f)
            reelOf(right, after, alpha = 1f)
        }
        drawPath(label, paper)
        clipPath(label) { band() }
        drawText(titleLines, topLeft = Offset(210f * u, 74f * u))
        drawText(authorLine, topLeft = Offset(210f * u, 146f * u))
        val foot = (452f * u) - brand.size.height / 2
        drawText(brand, topLeft = Offset(92f * u, foot))
        drawText(lengthText, topLeft = Offset(908f * u - lengthText.size.width, foot))
        drawRoundRect(Color(colors.ground(.7f, .3f)), Offset(92f * u, 78f * u), Size(84f * u, 84f * u), CornerRadius(10f * u))
        drawText(side, topLeft = Offset(134f * u - side.size.width / 2, 120f * u - side.size.height / 2))
        for (x in 0..1) drawLine(ink.copy(alpha = .16f), Offset(210f * u, (136f + x * 58f) * u), Offset(908f * u, (136f + x * 58f) * u), 2f * u)

        drawPath(window, shine)
        drawPath(window, Color.Black.copy(alpha = .4f), style = Stroke(5f * u))
        drawPath(body, Color.White.copy(alpha = .16f), style = Stroke(3f * u))
    }

    private fun DrawScope.band() {
        val top = 226f * u
        val size = IntSize((888f * u).roundToInt(), (184f * u).roundToInt())
        if (marble != null) {
            drawImage(marble, dstOffset = IntOffset((56f * u).roundToInt(), top.roundToInt()), dstSize = size)
        } else {
            drawRect(Color(colors.accent), Offset(56f * u, top), Size(888f * u, 184f * u))
        }
        for (y in floatArrayOf(226f, 404f)) drawRect(Color(colors.ground(.7f, .3f)), Offset(56f * u, y * u), Size(888f * u, 6f * u))
    }

    private fun DrawScope.reelOf(at: Offset, radius: Float, alpha: Float) {
        drawCircle(Color(0xFF3B2A20), radius * u, at, alpha)
        var ring = radius - 9f
        while (ring > HUB) {
            drawCircle(Color(0xFF563F31), ring * u, at, alpha * .55f, Stroke(1.6f * u))
            ring -= 17f
        }
    }

    private fun DrawScope.screw(at: Offset) {
        drawCircle(Color.Black.copy(alpha = .35f), 13f * u, at)
        drawCircle(Color.White.copy(alpha = .28f), 10f * u, at)
        drawLine(Color.Black.copy(alpha = .4f), at - Offset(7f * u, 4f * u), at + Offset(7f * u, 4f * u), 3f * u)
    }
}
