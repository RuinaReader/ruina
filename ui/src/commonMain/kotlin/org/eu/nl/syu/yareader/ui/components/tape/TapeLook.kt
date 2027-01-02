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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.image.MemoryCache
import org.eu.nl.syu.yareader.image.decodeLargePicture
import org.eu.nl.syu.yareader.image.finish
import org.eu.nl.syu.yareader.image.memorySize
import org.eu.nl.syu.yareader.image.release
import org.eu.nl.syu.yareader.ui.components.book.BookColors
import org.eu.nl.syu.yareader.ui.components.book.ClothBinding
import org.eu.nl.syu.yareader.ui.components.book.MarbledPaper
import org.eu.nl.syu.yareader.ui.components.book.mixColor
import org.eu.nl.syu.yareader.ui.theme.draw

/** The width of the case of a cassette to its height. */
internal const val CASE_RATIO = 2f / 3f

/**
 * What an audiobook looks like: it is a cassette.
 *
 * @property case the front of its case, with the cover of the book on the card inside.
 * @property marble a strip of paper for the label of the cassette.
 */
@Immutable
internal class TapeLook(val case: ImageBitmap, val marble: ImageBitmap, val colors: BookColors)

internal object TapeLooks {
    private val log = SRLog.create("tapelooks")
    private val worker = Dispatchers.Default.limitedParallelism(1)
    private val ready = MemoryCache<String, TapeLook>(16 shl 20) { it.case.memorySize + it.marble.memorySize }

    fun clear() = ready.clear()

    private fun key(book: AudiobookInfo, width: Int) = "${book.id}|${book.coverUri}|${book.title}|${book.artist}|$width"

    fun cached(book: AudiobookInfo, width: Int): TapeLook? = ready[key(book, width)]

    suspend fun load(book: AudiobookInfo, width: Int): TapeLook = withContext(worker) {
        cached(book, width) ?: run {
            val height = (width / CASE_RATIO).roundToInt()
            val picture = book.coverUri?.let { readPicture(it, height) }
            try {
                val colors = if (picture != null) {
                    BookColors.of(picture)
                } else {
                    val sample = ClothBinding.paint(AppServices.current.printedText, book.title, book.artist.orEmpty(), 60, 90)
                    try {
                        BookColors.of(sample)
                    } finally {
                        sample.release()
                    }
                }
                val marble = MarbledPaper.paint(colors.marble, colors.seed, 360, 160)
                val case = ImageBitmap(width, height).apply { draw { drawCase(book, picture, colors) } }.finish()
                TapeLook(case, marble, colors).also { ready[key(book, width)] = it }
            } finally {
                picture?.release()
            }
        }
    }

    private fun readPicture(address: String, height: Int): ImageBitmap? = try {
        AppServices.current.audioLibrary.openCover(address)?.use { it.readBytes() }?.let { decodeLargePicture(it, height * 2 / 3) }
    } catch (e: Exception) {
        log.error("can't read the cover '$address'", e)
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    private fun DrawScope.drawCase(book: AudiobookInfo, picture: ImageBitmap?, colors: BookColors) {
        val w = size.width
        val h = size.height
        val round = Path().apply { addRoundRect(RoundRect(Rect(0f, 0f, w, h), CornerRadius(w * .022f))) }
        clipPath(round) {
            when {
                picture == null -> {
                    drawLabel(book, colors)
                    drawBrand(colors, h * .76f)
                }
                picture.width >= picture.height * .82f -> {
                    // Audiobooks mostly have square covers: below it there is room for the brand of the tape
                    drawMiddle(picture, 1f)
                    drawBrand(colors, w)
                }
                else -> drawMiddle(picture, CASE_RATIO)
            }
            drawPlastic()
        }
    }

    /** The middle of [picture] in these proportions, as wide as the case. */
    private fun DrawScope.drawMiddle(picture: ImageBitmap, ratio: Float) {
        val width = minOf(picture.width.toFloat(), picture.height * ratio)
        val height = width / ratio
        drawImage(
            picture,
            IntOffset(((picture.width - width) / 2).toInt(), ((picture.height - height) / 2).toInt()), IntSize(width.toInt(), height.toInt()),
            dstSize = IntSize(size.width.toInt(), (size.width / ratio).roundToInt())
        )
    }

    /** Without a cover someone has written the title on a label. */
    private fun DrawScope.drawLabel(book: AudiobookInfo, colors: BookColors) {
        val w = size.width
        val h = size.height
        val paper = MarbledPaper.paint(colors.marble, colors.seed, 160, 240)
        try {
            drawImage(paper, dstSize = IntSize(w.toInt(), h.toInt()))
        } finally {
            paper.release()
        }
        val label = Rect(w * .12f, h * .1f, w * .88f, h * .66f)
        drawRect(Color(0x40000000), label.topLeft + Offset(0f, h * .008f), Size(label.width + w * .008f, label.height + h * .004f))
        drawRect(Color(0xFFF6EFDD), label.topLeft, label.size)
        val inner = label.deflate(w * .03f)
        drawRect(Color(colors.ground(.7f, .3f)), inner.topLeft, inner.size, style = Stroke(w * .008f))
        val letters = w * if (book.title.length > 28) .075f else .095f
        val room = (label.width - w * .13f).toInt()
        val title = AppServices.current.printedText.layout(book.title, Color(0xFF2B231C), letters, room, 4, line = TextUnit.Unspecified)
        drawText(title, topLeft = Offset(label.left + w * .065f, label.top + (label.height - title.size.height) * .42f))
    }

    /** The lower part of the card, where the brand of the tape stands. */
    private fun DrawScope.drawBrand(colors: BookColors, top: Float) {
        val w = size.width
        val h = size.height
        drawRect(Color(colors.ground(.55f, .17f)), Offset(0f, top), Size(w, h - top))
        drawRect(Color(colors.accent), Offset(0f, top), Size(w, h * .012f))
        drawReels(Offset(w / 2, top + (h - top) / 2 + h * .006f), w * .46f, Color(mixColor(colors.accent, Color.White.toArgb(), .55f)))
    }

    /** The two reels of a cassette: how one tells a tape from a book. */
    private fun DrawScope.drawReels(at: Offset, width: Float, color: Color) {
        val line = Stroke(width * .035f)
        val r = width * .15f
        drawRoundRect(color, at - Offset(width / 2, r), Size(width, r * 2), CornerRadius(r), style = line)
        for (side in intArrayOf(-1, 1)) drawCircle(color, r * .48f, at + Offset(side * (width / 2 - r), 0f), style = line)
        drawLine(color, at + Offset(-width * .16f, r * .5f), at + Offset(width * .16f, r * .5f), line.width)
    }

    private fun DrawScope.drawPlastic() {
        val w = size.width
        val h = size.height
        // The hinge on the left, and light that falls across the lid
        val hinge = Brush.horizontalGradient(
            0f to Color(0x55FFFFFF), .3f to Color(0x14FFFFFF), .46f to Color(0x4A000000), .6f to Color(0x24FFFFFF), 1f to Color(0x00FFFFFF), endX = w * .12f
        )
        drawRect(hinge, size = Size(w * .12f, h))
        val light = Brush.linearGradient(
            .28f to Color(0x00FFFFFF), .44f to Color(0x33FFFFFF), .5f to Color(0x0DFFFFFF), .52f to Color(0x00FFFFFF),
            start = Offset(w * .2f, 0f), end = Offset(w, h * .62f)
        )
        drawRect(light)
        drawRoundRect(Color(0x4DFFFFFF), Offset(w, w) * .006f, Size(w * .988f, h - w * .012f), CornerRadius(w * .02f), style = Stroke(w * .012f))
    }
}

@Composable
internal fun rememberTapeLook(book: AudiobookInfo?, widthPx: Int): State<TapeLook?> =
    produceState(book?.let { TapeLooks.cached(it, widthPx) }, book?.id, book?.coverUri, book?.title, book?.artist, widthPx) {
        value = book?.let { TapeLooks.load(it, widthPx) }
    }
