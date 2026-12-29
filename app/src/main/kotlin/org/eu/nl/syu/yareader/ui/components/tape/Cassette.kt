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

package org.eu.nl.syu.yareader.ui.components.tape

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.em
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import org.eu.nl.syu.yareader.core.animationsEnabled
import org.eu.nl.syu.yareader.ui.components.book.BookColors
import org.eu.nl.syu.yareader.ui.components.book.mixColor
import org.eu.nl.syu.yareader.ui.theme.Literata

/** The width of a cassette to its height. */
internal const val CASSETTE_RATIO = 1.57f

/**
 * A clear cassette with a book on it, as one can see how the tape runs in it: from the full reel on the
 * left to the empty one on the right. The fuller a reel is the more slowly it turns, as with a real one.
 *
 * @param length how long it is, which every tape says.
 * @param isBlank whether it has no book, so that there is no [look] to wait for.
 * @param heard how much of the whole book has been heard, from 0 to 1. Only read outside of composition.
 */
@Composable
internal fun Cassette(
    look: TapeLook?,
    title: String,
    author: String,
    length: String = "",
    heard: () -> Float,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    isBlank: Boolean = false
) {
    val context = LocalContext.current
    val share by rememberUpdatedState(heard)
    val tape = remember { Tape(share()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(tape, lifecycle) {
        // Not while the screen is off, which is how one mostly listens
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { share().coerceIn(0f, 1f) }.collect { tape.windTo(it, animationsEnabled(context)) }
        }
    }
    LaunchedEffect(isPlaying, lifecycle) {
        if (!isPlaying || !animationsEnabled(context)) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // With the frames of the screen: any clock of its own would make it stumble
            var last = withFrameNanos { it }
            while (true) withFrameNanos { now ->
                tape.play((now - last) / 1e9f)
                last = now
            }
        }
    }
    val appear = remember { Animatable(if (look == null && !isBlank) 0f else 1f) }
    LaunchedEffect(look != null) { if (look != null) appear.animateTo(1f, tween(320)) }
    val texts = rememberTextMeasurer(4)
    val face = Literata
    val colors = look?.colors ?: BookColors.HOUSE
    // What moves lies in layers of its own, and the rest is kept as pictures behind and in front of it
    BoxWithConstraints(modifier = modifier.aspectRatio(CASSETTE_RATIO).graphicsLayer { alpha = appear.value }.drawBehind { drawShadow() }) {
        val width = maxWidth
        val kept = Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        val plastic = Color(mixColor(colors.ground(.5f, .72f), android.graphics.Color.WHITE, .45f))
        Spacer(kept.drawWithCache {
            val back = Back(size.width / 1000f, plastic)
            onDrawBehind { back.draw(this) }
        })
        Spacer(kept.drawBehind { drawTape(tape.wound) })
        for (isLeft in booleanArrayOf(true, false)) {
            val hub = width * (HUB_SIZE / 1000f)
            Spacer(
                modifier = Modifier
                    .offset(width * ((if (isLeft) LEFT else RIGHT) / 1000f) - hub / 2, width * (MIDDLE / 1000f) - hub / 2)
                    .size(hub)
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        rotationZ = if (isLeft) tape.leftTurn else tape.rightTurn
                    }
                    .drawBehind { drawHub(Color(colors.accent)) }
            )
        }
        Spacer(kept.drawWithCache {
            val front = Front(this, colors, plastic, look?.marble, texts, face, title, author, length)
            onDrawBehind { front.draw(this) }
        })
    }
}

/** How the tape lies on the two reels. */
@Stable
private class Tape(heard: Float) {
    /** How much of it is on the right reel. In small steps: each one means drawing it again. */
    var wound by mutableFloatStateOf(step(heard))
        private set

    // Each reel adds up its own way. It can't be told from the length of the tape that has run through,
    // because the reels change their size on the way.
    var leftTurn by mutableFloatStateOf(0f)
        private set
    var rightTurn by mutableFloatStateOf(0f)
        private set

    private var exact = heard

    fun play(seconds: Float) = run(TAPE_SPEED * seconds.coerceAtMost(.1f))

    /** Moves so many thousandths of the width of the cassette from the left reel to the right one, or back. */
    private fun run(tape: Float) {
        // To the left: the tape leaves the left reel on its outer side
        leftTurn = (leftTurn - Math.toDegrees((tape / radius(1f - exact)).toDouble()).toFloat()) % 360f
        rightTurn = (rightTurn - Math.toDegrees((tape / radius(exact)).toDouble()).toFloat()) % 360f
    }

    /** After a jump to another place it is wound there, as fast as one can. */
    suspend fun windTo(heard: Float, isAnimated: Boolean) {
        val from = exact
        val way = heard - from
        if (abs(way) < .003f || !isAnimated) {
            exact = heard
            wound = step(heard)
            return
        }
        val turns = 6000f * abs(way).coerceIn(.12f, .5f) * sign(way)
        var done = 0f
        animate(0f, 1f, animationSpec = tween(650 + (abs(way) * 900).toInt(), easing = FastOutSlowInEasing)) { value, _ ->
            exact = from + way * value
            wound = step(exact)
            run(turns * (value - done))
            done = value
        }
    }

    private fun step(heard: Float) = (heard * 1500).roundToInt() / 1500f
}

/** How far the tape reaches on a reel with this [share] of it. It is the same tape, so the areas add up. */
private fun radius(share: Float) = sqrt(EMPTY * EMPTY + (FULL * FULL - EMPTY * EMPTY) * share.coerceIn(0f, 1f))

// All lengths are in thousandths of the width of the cassette. They are those of a real one.
private const val TAPE_SPEED = 120f
private const val EMPTY = 109f
private const val FULL = 250f
private const val HUB_SIZE = 218f
private const val LEFT = 293f
private const val RIGHT = 707f
private const val MIDDLE = 300f
private const val HEIGHT = 1000f / CASSETTE_RATIO
private const val HOLE = 60f
private const val STRAND = 4.5f
private const val ROLLER = 27f
private const val ROLLER_X = 72f
private const val ROLLER_Y = 578f
private val PAPER = Color(0xFFF7F0DF)
private val INK = Color(0xFF2B231C)
private val HUB_WHITE = Color(0xFFF4F1EA)
private val BROWN = Color(0xFF33241C)
private val RING = Color(0xFF4B372B)

private fun rounded(u: Float, left: Float, top: Float, right: Float, bottom: Float, corner: Float) = Path().apply {
    addRoundRect(RoundRect(Rect(left * u, top * u, right * u, bottom * u), CornerRadius(corner * u)))
}

/** Of the cassette on the desk. */
private fun DrawScope.drawShadow() {
    val u = size.width / 1000f
    drawRoundRect(Color.Black.copy(alpha = .16f), Offset(4f * u, 16f * u), Size(992f * u, size.height), CornerRadius(40f * u))
    drawRoundRect(Color.Black.copy(alpha = .2f), Offset(2f * u, 8f * u), Size(996f * u, size.height), CornerRadius(36f * u))
}

/** The tape on both reels, and its way from one to the other, around the rollers and along the lower edge. */
private fun DrawScope.drawTape(wound: Float) {
    val u = size.width / 1000f
    val before = radius(1f - wound)
    val after = radius(wound)
    for ((x, r) in arrayOf(LEFT to before, RIGHT to after)) {
        val at = Offset(x * u, MIDDLE * u)
        drawCircle(Color.Black.copy(alpha = .1f), (r + 7f) * u, at + Offset(3f * u, 9f * u))
        drawCircle(Color.Black.copy(alpha = .14f), (r + 3f) * u, at + Offset(2f * u, 5f * u))
    }
    // The line is drawn along its middle. Its outer side has to go over into the edge of the reel, without a step.
    val half = STRAND / 2
    val strand = Path().apply {
        // From the bottom of a roller around it, and then straight to where it touches the reel
        for ((x, r, side) in arrayOf(Triple(LEFT, before, -1), Triple(RIGHT, after, 1))) {
            val roller = Offset(if (side < 0) ROLLER_X else 1000f - ROLLER_X, ROLLER_Y)
            val way = roller - Offset(x, MIDDLE)
            val touch = atan2(way.y, way.x) - side * acos((r - half - ROLLER) / way.getDistance())
            val sweep = (Math.toDegrees(touch.toDouble()).toFloat() - 90f + 540f) % 360f - 180f
            arcTo(Rect(roller * u, ROLLER * u), 90f, sweep, forceMoveTo = true)
            // On around the reel for a bit, where it is wound up already
            arcTo(Rect(Offset(x, MIDDLE) * u, (r - half) * u), Math.toDegrees(touch.toDouble()).toFloat(), side * -30f, forceMoveTo = false)
        }
        moveTo(ROLLER_X * u, (ROLLER_Y + ROLLER) * u)
        lineTo((1000f - ROLLER_X) * u, (ROLLER_Y + ROLLER) * u)
    }
    drawPath(strand, BROWN, style = Stroke(STRAND * u, join = StrokeJoin.Round))
    for ((x, r) in arrayOf(LEFT to before, RIGHT to after)) {
        val at = Offset(x * u, MIDDLE * u)
        // Not in the middle: there one sees through the hub
        val wide = Stroke((r - HOLE) * u)
        drawCircle(BROWN, (r + HOLE) / 2 * u, at, style = wide)
        // Never wound quite evenly
        var ring = r - 5f
        var i = 0
        while (ring > EMPTY) {
            drawCircle(RING, ring * u, at, alpha = .25f + (i * 37 % 7) * .07f, style = Stroke(1.4f * u))
            ring -= 7f + (i * 53 % 5) * 2.2f
            i++
        }
        // Light on the wound tape: it stays where it is while the reel turns
        drawCircle(
            Brush.sweepGradient(
                0f to Color.Transparent, .07f to Color.White.copy(alpha = .05f), .125f to Color.White.copy(alpha = .2f), .18f to Color.White.copy(alpha = .05f),
                .26f to Color.Transparent, .56f to Color.Transparent, .625f to Color.White.copy(alpha = .15f), .7f to Color.Transparent, 1f to Color.Transparent,
                center = at
            ), (r + HOLE) / 2 * u, at, style = wide
        )
    }
}

private fun DrawScope.drawHub(mark: Color) {
    val u = size.width / HUB_SIZE
    val at = center
    fun ring(outer: Float, inner: Float, color: Color) = drawCircle(color, (outer + inner) / 2 * u, at, style = Stroke((outer - inner) * u))
    // One sees through the middle, where the player takes hold of it
    ring(108f, 50f, HUB_WHITE)
    ring(108f, 105f, Color.Black.copy(alpha = .16f))
    ring(79f, 77f, Color.Black.copy(alpha = .13f))
    ring(77f, 73f, Color.White)
    ring(56f, 50f, Color.Black.copy(alpha = .12f))
    for (i in 0 until 6) rotate(i * 60f + 30f, at) {
        drawRoundRect(HUB_WHITE, Offset(at.x - 8f * u, at.y - 53f * u), Size(16f * u, 20f * u), CornerRadius(3f * u))
        drawRoundRect(Color.Black.copy(alpha = .16f), Offset(at.x - 8f * u, at.y - 36f * u), Size(16f * u, 3f * u), CornerRadius(1.5f * u))
    }
    // The clip that holds the end of the tape. One sees by it how the reel turns.
    val clip = Rect(at, 92f * u)
    drawArc(Color.Black.copy(alpha = .22f), 22f, 40f, useCenter = false, topLeft = clip.topLeft, size = clip.size, style = Stroke(29f * u))
    drawArc(mark, 24f, 36f, useCenter = false, topLeft = clip.topLeft, size = clip.size, style = Stroke(23f * u))
    drawArc(Color.White.copy(alpha = .35f), 27f, 30f, useCenter = false, topLeft = clip.topLeft, size = clip.size, style = Stroke(5f * u))
}

/** The half of the shell behind the tape. */
private class Back(private val u: Float, private val plastic: Color) {
    private val body = rounded(u, 0f, 0f, 1000f, HEIGHT, 30f)
    private val holes = Path().apply { for (x in floatArrayOf(LEFT, RIGHT)) addOval(Rect(Offset(x * u, MIDDLE * u), 50f * u)) }
    private val shell = Path.combine(PathOperation.Difference, body, holes)

    fun draw(scope: DrawScope) = with(scope) {
        // Frosted: what is behind it is only felt
        drawPath(shell, plastic.copy(alpha = .93f))
        drawPath(shell, Brush.verticalGradient(listOf(Color.White.copy(alpha = .28f), Color.Transparent, Color.Black.copy(alpha = .1f)), endY = HEIGHT * u))
        // The two round rooms in which the reels turn
        for (x in floatArrayOf(LEFT, RIGHT)) {
            drawCircle(Color.White.copy(alpha = .3f), 266f * u, Offset(x * u, MIDDLE * u), style = Stroke(4f * u))
            drawCircle(Color.Black.copy(alpha = .1f), 262f * u, Offset(x * u, MIDDLE * u), style = Stroke(3f * u))
        }
        for (x in floatArrayOf(ROLLER_X, 1000f - ROLLER_X)) {
            val at = Offset(x * u, ROLLER_Y * u)
            drawCircle(HUB_WHITE, ROLLER * u, at)
            drawCircle(Color.Black.copy(alpha = .18f), ROLLER * u, at, style = Stroke(2f * u))
            drawCircle(Color.Black.copy(alpha = .5f), 6f * u, at)
        }
    }
}

/** The half of the shell in front of the tape, and what is stuck on it. */
private class Front(
    scope: CacheDrawScope,
    private val colors: BookColors,
    private val plastic: Color,
    private val marble: ImageBitmap?,
    texts: TextMeasurer,
    face: FontFamily,
    title: String,
    author: String,
    length: String
) {
    private val u = scope.size.width / 1000f
    private val body = rounded(u, 0f, 0f, 1000f, HEIGHT, 30f)
    private val rim = rounded(u, 9f, 9f, 991f, HEIGHT - 9f, 23f)
    private val label = rounded(u, 106f, 26f, 894f, 134f, 9f)
    private val foot = Path().apply {
        moveTo(168f * u, HEIGHT * u)
        lineTo(188f * u, 492f * u)
        quadraticTo(190f * u, 480f * u, 203f * u, 480f * u)
        lineTo(797f * u, 480f * u)
        quadraticTo(810f * u, 480f * u, 812f * u, 492f * u)
        lineTo(832f * u, HEIGHT * u)
        close()
    }
    private val shine = Brush.linearGradient(
        0f to Color.Transparent, .3f to Color.Transparent, .34f to Color.White.copy(alpha = .16f), .44f to Color.White.copy(alpha = .06f), .441f to Color.Transparent,
        .47f to Color.Transparent, .471f to Color.White.copy(alpha = .09f), .5f to Color.White.copy(alpha = .05f), .501f to Color.Transparent,
        start = Offset(0f, 0f), end = Offset(900f * u, 760f * u)
    )
    private val lengthText = with(scope) {
        texts.measure(
            length.uppercase(),
            TextStyle(fontFamily = face, fontWeight = FontWeight.SemiBold, fontSize = (22f * u).toSp(), letterSpacing = .1.em, color = INK.copy(alpha = .62f))
        )
    }
    private val titleText = with(scope) {
        texts.measure(
            title, TextStyle(fontFamily = face, fontWeight = FontWeight.SemiBold, fontSize = ((if (title.length > 32) 33f else 42f) * u).toSp(), color = INK),
            overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = (724f * u).toInt().coerceAtLeast(1))
        )
    }
    private val authorText = with(scope) {
        texts.measure(
            author, TextStyle(fontFamily = face, fontSize = (25f * u).toSp(), color = INK.copy(alpha = .72f)),
            overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = (540f * u).toInt().coerceAtLeast(1))
        )
    }

    fun draw(scope: DrawScope) = with(scope) {
        // Here the plastic is thicker
        drawPath(foot, plastic.copy(alpha = .5f))
        drawPath(foot, Brush.verticalGradient(listOf(Color.White.copy(alpha = .4f), Color.White.copy(alpha = .06f)), startY = 480f * u, endY = HEIGHT * u))
        drawPath(foot, Color.White.copy(alpha = .7f), style = Stroke(3f * u))
        drawPath(foot, Color.Black.copy(alpha = .12f), style = Stroke(1.2f * u))
        // Where the player reaches in, and the felt that presses the tape to its head
        for ((x, r) in arrayOf(268f to 13f, 366f to 19f, 634f to 19f, 732f to 13f)) {
            val at = Offset(x * u, 580f * u)
            drawCircle(Color.Black.copy(alpha = .3f), r * u, at)
            drawCircle(Color.White.copy(alpha = .6f), r * u, at, style = Stroke(2.5f * u))
        }
        drawRoundRect(Color(0xFF8D8A84), Offset(432f * u, 590f * u), Size(136f * u, 9f * u), CornerRadius(4f * u))
        drawRoundRect(Color(0xFF7A4B2C), Offset(478f * u, 594f * u), Size(44f * u, 18f * u), CornerRadius(3f * u))

        drawPath(body, shine)
        // The tabs that protect it from being recorded over
        for (x in floatArrayOf(66f, 906f)) drawRoundRect(Color(colors.accent), Offset(x * u, 6f * u), Size(28f * u, 38f * u), CornerRadius(4f * u))
        sticker()
        drawPath(rim, Color.White.copy(alpha = .5f), style = Stroke(2.5f * u))
        drawPath(body, Color.Black.copy(alpha = .22f), style = Stroke(3f * u))
        for (at in arrayOf(Offset(36f, 36f), Offset(964f, 36f), Offset(27f, HEIGHT - 27f), Offset(973f, HEIGHT - 27f), Offset(500f, 512f))) screw(at * u)
    }

    private fun DrawScope.sticker() {
        translate(0f, 3f * u) { drawPath(label, Color.Black.copy(alpha = .22f)) }
        drawPath(label, PAPER)
        clipPath(label) {
            if (marble != null) {
                drawImage(marble, dstOffset = IntOffset((106f * u).roundToInt(), (116f * u).roundToInt()), dstSize = IntSize((788f * u).roundToInt(), (19f * u).roundToInt()))
            } else {
                drawRect(Color(colors.accent), Offset(106f * u, 116f * u), Size(788f * u, 19f * u))
            }
        }
        val hasAuthor = authorText.size.width > 0
        drawText(titleText, topLeft = Offset(134f * u, (if (hasAuthor) 56f else 71f) * u - titleText.size.height / 2))
        drawText(authorText, topLeft = Offset(134f * u, 95f * u - authorText.size.height / 2))
        drawText(lengthText, topLeft = Offset(870f * u - lengthText.size.width, 95f * u - lengthText.size.height / 2))
    }

    private fun DrawScope.screw(at: Offset) {
        drawCircle(Color.Black.copy(alpha = .25f), 17f * u, at + Offset(0f, 2f * u))
        drawCircle(Color(0xFFD9D6D0), 15f * u, at)
        drawCircle(Color(0xFF9A968E), 15f * u, at, style = Stroke(2f * u))
        for (turn in intArrayOf(35, 125)) rotate(turn.toFloat(), at) { drawLine(Color(0xFF6E6A63), at - Offset(8f * u, 0f), at + Offset(8f * u, 0f), 3.4f * u) }
    }
}
