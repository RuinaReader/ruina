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

import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.SeriesIcon
import org.eu.nl.syu.yareader.ui.theme.Literata
import kotlin.math.min
import kotlin.math.roundToInt

/** The room for a cover on the shelf, width to height. Books of other proportions stand on the same line. */
const val SHELF_RATIO = .64f

/** The cover of a book on the shelf. It is only read while drawing, so that its arrival is cheap. */
@Stable
class ShelfCover(look: BookLook?) {
    var look by mutableStateOf(look)
    val shown = Animatable(if (look == null) 0f else 1f)
}

@Composable
fun rememberShelfCover(book: BookInfo, covers: BookCovers?, widthPx: Int): ShelfCover {
    val cover = remember(book.id, book.fileInfo.pathNameWA, book.title, book.isOnlyListed, widthPx) { ShelfCover(BookLooks.cached(book, widthPx)) }
    LoadCover(cover, covers) { BookLooks.load(book, it, widthPx) }
    return cover
}

/**
 * The picture that was chosen for a series.
 *
 * @param book is shown instead if the picture can't be read.
 */
@Composable
fun rememberSeriesPicture(
    seriesName: String, icon: SeriesIcon, book: BookInfo, covers: BookCovers?, widthPx: Int
): ShelfCover {
    val key = "series|$seriesName|${icon.changed}"
    val cover = remember(key, widthPx) { ShelfCover(BookLooks.cachedPicture(key, widthPx)) }
    LoadCover(cover, covers) { loader ->
        BookLooks.loadPicture(key, widthPx) { loader.loadSeriesPicture(seriesName) } ?: BookLooks.load(book, loader, widthPx)
    }
    return cover
}

@Composable
private fun LoadCover(cover: ShelfCover, covers: BookCovers?, load: suspend (BookCovers) -> BookLook?) {
    // Decided once: the effect has to stay when the cover arrives, because it also lets it appear
    val isMissing = remember(cover) { cover.look == null }
    if (isMissing && covers != null) {
        LaunchedEffect(cover, covers) {
            if (cover.look == null) {
                delay(COVER_DELAY)
                cover.look = load(covers)
            }
            cover.shown.animateTo(1f, tween(180))
        }
    }
}

/**
 * A tile of the shelf: a book, or a pile of them, with a title below.
 *
 * There can be many of these on the screen and they come and go quickly, so a tile is only made of
 * its two lines of text. Everything else is drawn.
 *
 * @param behind the covers that show from behind the first one, the nearest first. Two lean to the right;
 * a third one leans to the left, which makes a pile of three books and a longer series look different.
 * @param missing the mark on a book whose file is gone.
 * @param lock the mark on a book that is encrypted.
 */
@Composable
fun ShelfBook(
    cover: ShelfCover,
    behind: List<ShelfCover>,
    title: String,
    subtitle: String,
    readFraction: Float?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    missing: MissingMark? = null,
    lock: LockMark? = null
) {
    val blank = MaterialTheme.colorScheme.surfaceContainerHigh
    val mark = MaterialTheme.colorScheme.primary
    val check = MaterialTheme.colorScheme.onPrimary
    Column(
        modifier = modifier
            .drawWithCache { drawShelf(cover, behind, readFraction, selected, blank, mark, check, missing, lock) }
            .then(if (lock == null) Modifier else Modifier.semantics { stateDescription = lock.description })
            .layout { measurable, constraints ->
                val text = measurable.measure(constraints)
                val top = (constraints.maxWidth / SHELF_RATIO).roundToInt() + 14.dp.roundToPx()
                val height = top + maxOf(text.height, 62.dp.roundToPx())
                layout(constraints.maxWidth, constraints.constrainHeight(height)) { text.place(0, top) }
            }
    ) {
        Text(text = title, style = TITLE_STYLE.copy(fontFamily = Literata), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private val TITLE_STYLE =
    TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 19.sp)

private fun CacheDrawScope.drawShelf(
    cover: ShelfCover,
    behind: List<ShelfCover>,
    readFraction: Float?,
    selected: Boolean,
    blank: Color,
    mark: Color,
    check: Color,
    missing: MissingMark?,
    lock: LockMark?
): DrawResult {
    val ground = size.width / SHELF_RATIO
    val pile = if (behind.isEmpty()) null else PileLayout(size.width, density)
    val inset = pile?.start ?: 0f
    val width = pile?.width ?: size.width
    val hinge = hingeBrush(width - EDGE.toPx())
    val shade = Brush.verticalGradient(
        listOf(Color.Black.copy(alpha = .34f), Color.Transparent), startY = 0f, endY = 12.dp.toPx()
    )
    val ribbon = Path()
    return onDrawBehind {
        if (pile != null) {
            behind.getOrNull(2)?.let { other ->
                translate(inset + pile.left.shift) {
                    rotate(pile.left.degrees, Offset(width, ground)) { drawCover(other, width, ground, hinge, shade, blank) }
                }
            }
            for (i in min(behind.lastIndex, 1) downTo 0) {
                val lean = pile.right[i]
                translate(inset + lean.shift) {
                    rotate(lean.degrees, Offset(0f, ground)) { drawCover(behind[i], width, ground, hinge, shade, blank) }
                }
            }
        }
        val lift = if (selected) 1f else 0f
        translate(inset, -6.dp.toPx() * lift) {
            drawCover(
                cover, width, ground, hinge, shade, blank, ribbon.takeIf { readFraction != null }, readFraction ?: 0f,
                if (missing == null) 1f else MISSING_COVER_ALPHA
            )
            missing?.draw(this, Offset(width / 2, ground - width / (cover.look?.aspectRatio ?: DEFAULT_RATIO) / 2), width * .24f)
            lock?.draw(this, Offset(0f, ground - width / (cover.look?.aspectRatio ?: DEFAULT_RATIO)), width)
            if (selected) drawCheck(width, ground, cover.look?.aspectRatio ?: DEFAULT_RATIO, mark, check)
        }
    }
}

fun DrawScope.drawCover(
    cover: ShelfCover,
    width: Float,
    ground: Float,
    hinge: Brush,
    shade: Brush,
    blank: Color,
    ribbon: Path? = null,
    readFraction: Float = 0f,
    strength: Float = 1f
) {
    val look = cover.look
    val height = width / (look?.aspectRatio ?: DEFAULT_RATIO)
    val edge = EDGE.toPx()
    val front = Size(width - edge, height - edge)
    translate(0f, ground) {
        drawRect(shade, Offset(3.dp.toPx(), 0f), Size(width - 5.dp.toPx(), 12.dp.toPx()))
    }
    translate(0f, ground - height) {
        val alpha = cover.shown.value * strength
        if (alpha < 1f) drawRect(blank, size = front)
        if (look == null || alpha <= 0f) return@translate
        drawBoards(look, front, edge, alpha)
        drawImage(
            look.cover, dstOffset = IntOffset.Zero, dstSize = IntSize(front.width.roundToInt(), front.height.roundToInt()),
            alpha = alpha
        )
        drawRect(hinge, size = front, alpha = alpha)
        if (ribbon != null) drawRibbon(ribbon, front, readFraction, Color(look.colors.accent), alpha)
    }
}

private fun DrawScope.drawCheck(width: Float, ground: Float, ratio: Float, mark: Color, check: Color) {
    val height = width / ratio
    val edge = EDGE.toPx()
    drawRect(mark.copy(alpha = .42f), Offset(0f, ground - height), Size(width - edge, height - edge))
    val center = Offset((width - edge) / 2, ground - height / 2)
    val r = 18.dp.toPx()
    drawCircle(mark, r, center)
    val tick = Path().apply {
        moveTo(center.x - r * .42f, center.y + r * .02f)
        lineTo(center.x - r * .1f, center.y + r * .34f)
        lineTo(center.x + r * .46f, center.y - r * .3f)
    }
    drawPath(tick, check, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
}

private val EDGE = 4.dp
private const val DEFAULT_RATIO = 2f / 3f

/** What is pressed is lifted a little, and what the mouse is on somewhat less. Unlike an animated state it costs nothing until it is needed. */
object LiftIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = LiftNode(interactionSource)
    override fun hashCode(): Int = -1
    override fun equals(other: Any?) = other === this
}

private class LiftNode(private val interactions: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private val lift = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            var isPressed = false
            var isBelowMouse = false
            interactions.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> isPressed = true
                    is PressInteraction.Release, is PressInteraction.Cancel -> isPressed = false
                    is HoverInteraction.Enter -> isBelowMouse = true
                    is HoverInteraction.Exit -> isBelowMouse = false
                    else -> return@collect
                }
                val height = if (isPressed) 1f else if (isBelowMouse) .6f else 0f
                launch { lift.animateTo(height, tween(if (height > lift.value) 110 else 180)) }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val amount = lift.value
        if (amount == 0f) return drawContent()
        translate(0f, -5.dp.toPx() * amount) {
            scale(1f + .025f * amount) { this@draw.drawContent() }
        }
    }
}
