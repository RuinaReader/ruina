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

package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.reader.Quote
import org.eu.nl.syu.yareader.ui.theme.PrintedText
import org.eu.nl.syu.yareader.ui.theme.draw

/**
 * What a quote is printed on.
 *
 * @property texture the picture of the paper, if it has one
 * @property isTiled it is repeated, and not as large as the page
 * @property font of the quote itself
 */
class QuoteLook(val ground: Color, val ink: Color, val texture: ImageBitmap?, val isTiled: Boolean, val font: FontFamily)

/** The logo in one colour: the book, and the strokes of the name. */
class QuoteLogo(val mark: Path, val name: Path)

/** @property origin lines below the quote that say where it is from: the first one is the title, if it has one */
class QuoteOrigin(val title: String?, val author: String?, val place: String?) {
    val isEmpty: Boolean get() = title == null && author == null && place == null
}

/**
 * A quote set like a passage in a book. It looks the same on all screens, because it is measured in its own pixels.
 *
 * @param cover stands next to the origin
 * @param logo in the margin below everything, so that nothing moves for it
 */
class QuotePicture(
    quote: Quote, origin: QuoteOrigin, private val cover: ImageBitmap?, private val look: QuoteLook, text: PrintedText, private val logo: QuoteLogo?
) {
    private class Line(val text: TextLayoutResult, val x: Float, val y: Float)

    private val lines = mutableListOf<Line>()
    private val coverPlace: Pair<Offset, Size>?
    private val ruleY: Float?

    val width = WIDTH
    val height: Int
    private val contentHeight: Float

    init {
        val length = quote.paragraphs.sumOf { it.text.length }
        val size = SIZES.first { length <= it.first }.second
        val room = WIDTH - 2 * SIDE
        var y = 0f
        quote.paragraphs.forEachIndexed { index, paragraph ->
            val before = quote.paragraphs.getOrNull(index - 1)
            if (before != null && (paragraph.isCentered || before.isCentered)) y += size * .7f
            val style = TextStyle(
                color = look.ink, fontSize = size.sp, fontFamily = look.font, lineHeight = LINE.em,
                textAlign = if (paragraph.isCentered) TextAlign.Center else TextAlign.Start,
                textIndent = if (quote.isIndented(index)) TextIndent(firstLine = (size * 1.3f).sp) else null,
                lineBreak = LineBreak.Paragraph, hyphens = Hyphens.Auto
            )
            val line = text.layout(styled(paragraph), style, room)
            lines += Line(line, SIDE.toFloat(), y)
            y += line.size.height
        }
        val textHeight = y

        val small = TextStyle(color = look.ink.copy(alpha = .62f), fontSize = 30.sp, lineHeight = 1.4.em)
        val side = if (cover != null && !origin.isEmpty) COVER_WIDTH + 32 else 0
        val about = listOfNotNull(
            origin.title?.let { it to small.copy(color = look.ink.copy(alpha = .9f), fontSize = 40.sp, fontStyle = FontStyle.Italic, fontFamily = look.font) },
            origin.author?.let { it to small.copy(color = look.ink.copy(alpha = .78f), fontSize = 35.sp, fontFamily = look.font) },
            origin.place?.let { it to small.copy(fontSize = 30.sp, fontFamily = look.font) }
        ).map { (words, style) -> text.layout(AnnotatedString(words), style, room - side, lines = 2) }

        if (about.isEmpty()) {
            ruleY = null
            coverPlace = null
        } else {
            val aboutHeight = about.sumOf { it.size.height }.toFloat()
            ruleY = if (side == 0) y + GAP else null
            y += GAP + if (side == 0) GAP * .6f else 0f
            val coverHeight = cover?.takeIf { side > 0 }?.let { COVER_WIDTH * it.height / it.width.toFloat() }
            val blockHeight = max(aboutHeight, coverHeight ?: 0f)
            coverPlace = coverHeight?.let { Offset(SIDE.toFloat(), y + (blockHeight - it) / 2) to Size(COVER_WIDTH.toFloat(), it) }
            var lineY = y + (blockHeight - aboutHeight) / 2
            for (line in about) {
                lines += Line(line, (SIDE + side).toFloat(), lineY)
                lineY += line.size.height
            }
            y += blockHeight
        }
        // A short one doesn't become a strip
        height = max(ceil(y).toInt() + 2 * TOP, if (textHeight < WIDTH / 2) WIDTH * 5 / 8 else 0)
        contentHeight = y
    }

    private fun styled(paragraph: Quote.Paragraph) = buildAnnotatedString {
        for (part in paragraph.parts) {
            val style = SpanStyle(
                fontStyle = if (part.isItalic) FontStyle.Italic else null,
                fontWeight = if (part.isBold) FontWeight.Bold else null,
                baselineShift = if (part.isRaised) BaselineShift.Superscript else null,
                fontSize = if (part.isRaised) .65.em else TextUnit.Unspecified
            )
            withStyle(style) { append(part.text) }
        }
    }

    /** As large as what is drawn on. */
    fun draw(scope: DrawScope) = with(scope) {
        scale(size.width / this@QuotePicture.width, pivot = Offset.Zero) { drawAll() }
    }

    private fun DrawScope.drawAll() {
        val whole = Size(this@QuotePicture.width.toFloat(), this@QuotePicture.height.toFloat())
        drawRect(look.ground, size = whole)
        look.texture?.let { drawTexture(it, whole) }
        val top = (whole.height - contentHeight) / 2
        ruleY?.let { drawRect(look.ink.copy(alpha = .35f), Offset(SIDE.toFloat(), top + it), Size(72f, 2f)) }
        coverPlace?.let { (place, size) ->
            val at = place + Offset(0f, top)
            for (step in 1..6) drawRect(Color.Black.copy(alpha = .05f), at + Offset(step * .8f, step * 1.6f), size)
            drawImage(
                checkNotNull(cover), dstOffset = IntOffset(at.x.roundToInt(), at.y.roundToInt()), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                filterQuality = FilterQuality.High
            )
        }
        for (line in lines) drawText(line.text, topLeft = Offset(line.x, top + line.y))
        logo?.let { drawLogo(it, whole) }
    }

    private fun DrawScope.drawLogo(logo: QuoteLogo, whole: Size) {
        val color = look.ink.copy(alpha = .55f)
        val top = whole.height - (TOP + MARK_SIZE) / 2
        val nameX = whole.width - SIDE - logo.name.getBounds().width * NAME_SCALE - PEN / 2
        withTransform({
            // Beside the pages of the book
            translate(nameX, top + PAGES_TOP * MARK_SCALE + PEN / 2)
            scale(NAME_SCALE, NAME_SCALE, Offset.Zero)
        }) { drawPath(logo.name, color, style = Stroke(PEN / NAME_SCALE, cap = StrokeCap.Square, join = StrokeJoin.Round)) }
        withTransform({
            translate(nameX - PEN / 2 - MARK_SIZE - 12, top)
            scale(MARK_SCALE, MARK_SCALE, Offset.Zero)
            translate(-MARK_START, -MARK_START)
        }) { drawPath(logo.mark, color) }
    }

    private fun DrawScope.drawTexture(picture: ImageBitmap, whole: Size) = clipRect(0f, 0f, whole.width, whole.height) {
        if (look.isTiled) {
            for (y in 0 until whole.height.toInt() step picture.height)
                for (x in 0 until whole.width.toInt() step picture.width) drawImage(picture, Offset(x.toFloat(), y.toFloat()))
        } else {
            val scale = max(whole.width / picture.width, whole.height / picture.height)
            val size = IntSize(ceil(picture.width * scale).toInt(), ceil(picture.height * scale).toInt())
            drawImage(picture, dstOffset = IntOffset(((whole.width - size.width) / 2).toInt(), ((whole.height - size.height) / 2).toInt()), dstSize = size)
        }
    }

    fun toImage(): ImageBitmap = ImageBitmap(width, height).also { image -> image.draw { draw(this) } }

    private companion object {
        /** In pixels, like all the others: as wide as the screen of most phones. */
        const val WIDTH = 1080
        const val SIDE = 104
        const val TOP = 112
        const val GAP = 52f
        const val COVER_WIDTH = 128
        const val LINE = 1.42f

        /** Where the square of the mark begins in its drawing, and the pages in the square. */
        const val MARK_START = 18f
        const val PAGES_TOP = 13f
        const val MARK_SIZE = 38f
        const val MARK_SCALE = MARK_SIZE / 72
        const val NAME_SCALE = .3f
        const val PEN = 3.4f

        /** How large the letters are, by the number of them. */
        val SIZES = listOf(90 to 66, 220 to 56, 500 to 48, 1100 to 42, Int.MAX_VALUE to 36)
    }
}
