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

package org.eu.nl.syu.yareader.ui.screens.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.BookReading
import org.eu.nl.syu.yareader.ui.components.book.BookColors
import org.eu.nl.syu.yareader.ui.components.book.BookLooks
import org.eu.nl.syu.yareader.ui.components.book.colorOfHsl
import org.eu.nl.syu.yareader.ui.components.book.hslOf
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.ui.theme.LocalIsDarkTheme

/** The colours of the books in the charts, which are those of their covers. They are only asked for while drawing. */
@Stable
class Cloths(private val isDark: Boolean, private val unknown: Color) {
    private val known = mutableStateMapOf<Long, Color>()

    operator fun get(book: Long): Color = known[book] ?: unknown

    fun add(book: Long, colors: BookColors) {
        // A white or black cover has to stand out from the page
        val (hue, saturation, lightness) = hslOf(colors.ground)
        known[book] = Color(colorOfHsl(hue, saturation, if (isDark) lightness.coerceIn(.36f, .74f) else lightness.coerceIn(.22f, .62f)))
    }

    operator fun contains(book: Long) = book in known
}

/** @param books those that are most important first: the covers are looked at one after the other. */
@Composable
fun rememberCloths(books: List<BookInfo>, covers: BookCovers?, coverWidth: Int): Cloths {
    val isDark = LocalIsDarkTheme.current
    val unknown = MaterialTheme.colorScheme.outlineVariant
    val cloths = remember(isDark, unknown) { Cloths(isDark, unknown) }
    LaunchedEffect(books, covers, coverWidth, cloths) {
        if (covers != null) for (book in books) {
            val id = book.id ?: continue
            if (id !in cloths) BookLooks.load(book, covers, coverWidth)?.let { cloths.add(id, it.colors) }
        }
    }
    return cloths
}

/**
 * What was read, as piles of books that lie on a line: the longer the thicker.
 *
 * @param labels what is written below each pile, null for nothing.
 * @param times what is written above each pile if there is room for it.
 * @param full how much time would be as high as the chart, unless there is a higher pile.
 * @param chosen the index of the only pile that is shown in full colour.
 */
@Composable
fun BookPiles(
    piles: List<List<BookReading>>,
    labels: List<String?>,
    times: List<String>,
    full: Long,
    cloths: Cloths,
    description: String,
    modifier: Modifier = Modifier,
    chosen: Int? = null,
    grown: () -> Float = { 1f },
    onChoose: ((Int) -> Unit)? = null
) {
    val text = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val line = MaterialTheme.colorScheme.outline
    val highest = remember(piles, full) { max(full, piles.maxOfOrNull { pile -> pile.sumOf { it.time } } ?: 0L) }
    Canvas(
        modifier = modifier
            .semantics { contentDescription = description }
            .then(
                if (onChoose == null) Modifier else Modifier.pointerInput(piles) {
                    detectTapGestures { tap -> (tap.x / size.width * piles.size).toInt().takeIf { it in piles.indices }?.let(onChoose) }
                }
            )
    ) {
        val slot = size.width / piles.size
        val width = min(slot * .74f, 44.dp.toPx())
        val gap = 1.dp.toPx()
        val labelHeight = 24.dp.toPx()
        val ground = size.height - labelHeight
        // Above the highest pile there has to be room for its time
        val height = (ground - labelHeight) * grown()
        piles.forEachIndexed { index, pile ->
            val center = slot * (index + .5f)
            val alpha = if (chosen == null || chosen == index) 1f else .3f
            var top = ground
            pile.forEachIndexed { place, book ->
                val thickness = max(book.time.toFloat() / highest * height, 3.dp.toPx() * grown())
                // Not quite straight, like a real pile
                val shift = ((book.book * 37 + index * 11 + place * 5) % 7 - 3) * width * .012f
                drawLyingBook(cloths[book.book], Offset(center - width / 2 + shift, top - thickness), Size(width, (thickness - gap).coerceAtLeast(gap)), alpha)
                top -= thickness
            }
            if (pile.isNotEmpty()) {
                val time = text.measure(times[index], style, maxLines = 1, softWrap = false)
                if (time.size.width <= slot) drawText(time, topLeft = Offset(center - time.size.width / 2, top - time.size.height - gap * 2), alpha = alpha * grown())
            }
            labels[index]?.let {
                val name = text.measure(it, if (chosen == index) style.copy(fontWeight = FontWeight.Bold) else style, maxLines = 1, softWrap = false)
                val left = (center - name.size.width / 2).coerceIn(0f, max(0f, size.width - name.size.width))
                drawText(name, topLeft = Offset(left, size.height - name.size.height))
            }
        }
        drawLine(line, Offset(0f, ground), Offset(size.width, ground), 1.dp.toPx())
    }
}

private fun DrawScope.drawLyingBook(cloth: Color, at: Offset, size: Size, alpha: Float) {
    val corner = min(2.dp.toPx(), size.height / 2)
    drawRoundRect(cloth, at, size, CornerRadius(corner), alpha = alpha)
    // The bands across its spine
    if (size.width < 14.dp.toPx() || size.height < 4.dp.toPx()) return
    val band = 1.2f.dp.toPx()
    for (place in floatArrayOf(.14f, .84f)) drawRect(foilOn(cloth), at + Offset(size.width * place, 0f), Size(band, size.height), alpha = .4f * alpha)
}

private fun foilOn(cloth: Color) = if (cloth.luminance() > .45f) Color.Black else Color.White

/** The words a minute in each part of a time. Parts of which nothing is known are left out. */
@Composable
fun PaceLine(paces: List<Int?>, labels: List<String?>, description: String, modifier: Modifier = Modifier, grown: () -> Float = { 1f }) {
    val text = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val ink = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.semantics { contentDescription = description }) {
        val known = paces.withIndex().filter { it.value != null }
        if (known.isEmpty()) return@Canvas
        val lowest = known.minOf { it.value!! }
        val highest = known.maxOf { it.value!! }
        val step = if (highest - lowest > 80) 50 else 20
        val from = floor(lowest / step.toFloat()).toInt() * step
        val to = max(ceil(highest / step.toFloat()).toInt() * step, from + step)
        val labelHeight = 24.dp.toPx()
        val ground = size.height - labelHeight
        val slot = size.width / paces.size
        val top = 18.dp.toPx()
        fun heightOf(pace: Int) = ground - (pace - from) * (ground - top) / (to - from)
        for (pace in listOf(from, to)) {
            drawLine(line, Offset(0f, heightOf(pace)), Offset(size.width, heightOf(pace)), 1.dp.toPx())
            val name = text.measure(pace.toString(), style)
            drawText(name, topLeft = Offset(0f, heightOf(pace) - name.size.height))
        }
        val path = Path()
        // It grows out of its middle
        val middle = heightOf((lowest + highest) / 2)
        val points = known.map { (index, pace) -> Offset(slot * (index + .5f), middle + (heightOf(pace!!) - middle) * grown()) }
        points.forEachIndexed { index, point -> if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y) }
        drawPath(path, ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        points.forEachIndexed { index, point -> drawCircle(ink, if (index == points.lastIndex) 4.dp.toPx() else 2.5f.dp.toPx(), point) }
        labels.forEachIndexed { index, label ->
            if (label == null) return@forEachIndexed
            val name = text.measure(label, style, maxLines = 1, softWrap = false)
            val left = (slot * (index + .5f) - name.size.width / 2).coerceIn(0f, max(0f, size.width - name.size.width))
            drawText(name, topLeft = Offset(left, size.height - name.size.height))
        }
    }
}

/** How long was read in each hour of the day. */
@Composable
fun HoursOfDay(hours: LongArray, nameOf: (Int) -> String, description: String, modifier: Modifier = Modifier, grown: () -> Float = { 1f }) {
    val text = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val ink = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.outline
    Canvas(modifier.semantics { contentDescription = description }) {
        val most = hours.max().coerceAtLeast(1L)
        val ground = size.height - 24.dp.toPx()
        val slot = size.width / hours.size
        hours.forEachIndexed { hour, time ->
            if (time <= 0) return@forEachIndexed
            val height = max(ground * time / most * grown(), 1.dp.toPx())
            drawRect(ink, Offset(slot * hour + slot * .12f, ground - height), Size(slot * .76f, height))
        }
        drawLine(line, Offset(0f, ground), Offset(size.width, ground), 1.dp.toPx())
        for (hour in 0..18 step 6) {
            val name = text.measure(nameOf(hour), style, maxLines = 1, softWrap = false)
            drawText(name, topLeft = Offset(slot * hour + slot * .12f, size.height - name.size.height))
        }
    }
}

/** Books that stand on shelves with their backs to the front. They get smaller until all of them have room. */
@Composable
fun BooksOnShelf(books: List<BookInfo>, cloths: Cloths, description: String, modifier: Modifier = Modifier) {
    if (books.isEmpty()) return
    val text = rememberTextMeasurer(books.size * 2)
    val style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Literata, fontWeight = FontWeight.SemiBold)
    val line = MaterialTheme.colorScheme.outline
    Canvas(modifier.semantics { contentDescription = description }) {
        val shelves = shelvesOf(books, size.width / density, size.height / density)
        val scale = min(LARGEST, min(size.width / density / shelves.maxOf { it.width }, size.height / density / (shelves.size * SHELF_HEIGHT)))
        val step = SHELF_HEIGHT * scale * density
        val top = (size.height - step * shelves.size) / 2
        shelves.forEachIndexed { index, shelf ->
            val ground = top + step * (index + 1) - 2.dp.toPx()
            var left = (size.width - shelf.width * scale * density) / 2
            for (spine in shelf) {
                val spineSize = Size(spine.width * scale * density, spine.height * scale * density)
                val cloth = cloths[spine.book.id ?: 0]
                val at = Offset(left, ground - spineSize.height)
                drawRoundRect(cloth, at, Size(spineSize.width - 1.dp.toPx(), spineSize.height), CornerRadius(2.dp.toPx() * scale))
                val foil = foilOn(cloth)
                val band = Size(spineSize.width - 1.dp.toPx(), 1.5f.dp.toPx() * scale)
                for (place in listOf(.06f, .08f, .92f, .94f)) drawRect(foil, at + Offset(0f, spineSize.height * place), band, alpha = .4f)
                val name = spine.book.title.orEmpty()
                val room = spineSize.height * .8f
                var letters = min(17f, spine.width * .5f) * scale
                var title: TextLayoutResult
                do {
                    title = text.measure(
                        name, style.copy(textAlign = TextAlign.Center, fontSize = (letters / fontScale).sp, lineHeight = (letters * 1.1f / fontScale).sp), TextOverflow.Ellipsis,
                        maxLines = 2, constraints = Constraints(maxWidth = room.toInt().coerceAtLeast(1))
                    )
                    letters *= .9f
                } while (letters > 7f * scale && (title.hasVisualOverflow || title.size.height > spineSize.width * .86f))
                val center = at + Offset(spineSize.width / 2, spineSize.height / 2)
                // From the top down, as on English books
                if (title.size.height < spineSize.width) rotate(90f, center) {
                    drawText(title, foil.copy(alpha = .9f), center - Offset(title.size.width / 2f, title.size.height / 2f))
                }
                left += spineSize.width
            }
            drawLine(line, Offset(0f, ground), Offset(size.width, ground), 1.5f.dp.toPx())
        }
    }
}

private class Spine(val book: BookInfo, val width: Float, val height: Float)

/** In dp, like the sizes of the books. */
private const val SHELF_HEIGHT = 236f

/** How much larger than usual a few books are drawn. */
private const val LARGEST = 1.2f

private val List<Spine>.width get() = sumOf { it.width.toDouble() }.toFloat()

/** As many shelves as let the books be as large as possible, and all of them about equally full. */
private fun shelvesOf(books: List<BookInfo>, width: Float, height: Float): List<List<Spine>> {
    val spines = books.map { book ->
        // Always the same for the same book
        val seed = book.title.orEmpty().fold(7) { sum, char -> sum * 31 + char.code } and 0x7FFFFFFF
        Spine(book, 34f + seed % 17, 172f + seed / 17 % 40)
    }
    val all = spines.width
    val count = (1..books.size).maxByOrNull { min(LARGEST, min(width * it / all, height / (it * SHELF_HEIGHT))) } ?: return listOf(spines)
    var before = 0f
    return spines.groupBy { spine -> ((before + spine.width / 2) / all * count).toInt().also { before += spine.width } }.values.toList()
}
