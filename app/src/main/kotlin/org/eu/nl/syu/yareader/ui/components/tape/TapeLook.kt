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

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.ui.components.book.BookColors
import org.eu.nl.syu.yareader.ui.components.book.ClothBinding
import org.eu.nl.syu.yareader.ui.components.book.MarbledPaper
import org.eu.nl.syu.yareader.ui.components.book.mixColor
import org.eu.nl.syu.yareader.ui.theme.literataTypeface
import java.io.File
import kotlin.math.roundToInt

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
    private val ready = object : LruCache<String, TapeLook>(16 * 1024) {
        override fun sizeOf(key: String, value: TapeLook) = (value.case.asAndroidBitmap().byteCount / 1024).coerceAtLeast(1)
    }

    private fun key(book: AudiobookInfo, width: Int) = "${book.id}|${book.coverUri}|${book.title}|${book.artist}|$width"

    fun cached(book: AudiobookInfo, width: Int): TapeLook? = ready.get(key(book, width))

    suspend fun load(context: Context, book: AudiobookInfo, width: Int): TapeLook = withContext(worker) {
        cached(book, width) ?: run {
            val height = (width / CASE_RATIO).roundToInt()
            val picture = book.coverUri?.let { readPicture(context, it, height) }
            val colors = BookColors.of(
                picture?.asImageBitmap() ?: ClothBinding.paint(AppServices.current.printedText, book.title, book.artist.orEmpty(), 60, 90)
            )
            val marble = MarbledPaper.paint(colors.marble, colors.seed, 360, 160)
            TapeLook(paintCase(context, book, picture, colors, width, height).asImageBitmap(), marble, colors)
                .also { ready.put(key(book, width), it) }
        }
    }

    private fun readPicture(context: Context, address: String, height: Int): Bitmap? = try {
        val uri = address.toUri()
        fun open() = if (uri.scheme.isNullOrEmpty()) File(address).inputStream() else context.contentResolver.openInputStream(uri)
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, size) }
        var step = 1
        while (minOf(size.outHeight, size.outWidth) / (step * 2) >= height * 2 / 3) step *= 2
        open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = step }) }
    } catch (e: Exception) {
        log.error("can't read the cover '$address'", e)
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    private fun paintCase(context: Context, book: AudiobookInfo, picture: Bitmap?, colors: BookColors, width: Int, height: Int): Bitmap {
        val case = createBitmap(width, height)
        val canvas = Canvas(case)
        val w = width.toFloat()
        val h = height.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val round = Path().apply { addRoundRect(RectF(0f, 0f, w, h), w * .022f, w * .022f, Path.Direction.CW) }
        canvas.clipPath(round)
        when {
            picture == null -> {
                paintLabel(context, canvas, book, colors, w, h)
                paintBrand(canvas, colors, h * .76f, w, h)
            }
            picture.width >= picture.height * .82f -> {
                // Audiobooks mostly have square covers: below it there is room for the brand of the tape
                canvas.drawBitmap(picture, centered(picture, 1f), RectF(0f, 0f, w, w), paint)
                paintBrand(canvas, colors, w, w, h)
            }
            else -> canvas.drawBitmap(picture, centered(picture, CASE_RATIO), RectF(0f, 0f, w, h), paint)
        }
        paintPlastic(canvas, w, h)
        return case
    }

    /** The middle of [picture] in these proportions. */
    private fun centered(picture: Bitmap, ratio: Float): Rect {
        val width = minOf(picture.width.toFloat(), picture.height * ratio)
        val height = width / ratio
        val left = (picture.width - width) / 2
        val top = (picture.height - height) / 2
        return Rect(left.toInt(), top.toInt(), (left + width).toInt(), (top + height).toInt())
    }

    /** Without a cover someone has written the title on a label. */
    private fun paintLabel(context: Context, canvas: Canvas, book: AudiobookInfo, colors: BookColors, w: Float, h: Float) {
        val paper = MarbledPaper.paint(colors.marble, colors.seed, 160, 240).asAndroidBitmap()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(paper, null, RectF(0f, 0f, w, h), paint)
        val label = RectF(w * .12f, h * .1f, w * .88f, h * .66f)
        paint.color = 0x40000000
        canvas.drawRect(label.left, label.top + h * .008f, label.right + w * .008f, label.bottom + h * .012f, paint)
        paint.color = Color.rgb(0xF6, 0xEF, 0xDD)
        canvas.drawRect(label, paint)
        paint.color = colors.ground(.7f, .3f)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * .008f
        canvas.drawRect(label.left + w * .03f, label.top + w * .03f, label.right - w * .03f, label.bottom - w * .03f, paint)
        val ink = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = literataTypeface(context, isBold = true)
            color = Color.rgb(0x2B, 0x23, 0x1C)
        }
        fun write(text: String, size: Float, lines: Int): StaticLayout {
            ink.textSize = size
            return StaticLayout.Builder.obtain(text, 0, text.length, ink, (label.width() - w * .13f).toInt())
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build()
        }
        val title = write(book.title, w * if (book.title.length > 28) .075f else .095f, 4)
        canvas.save()
        canvas.translate(label.left + w * .065f, label.top + (label.height() - title.height) * .42f)
        title.draw(canvas)
        canvas.restore()
    }

    /** The lower part of the card, where the brand of the tape stands. */
    private fun paintBrand(canvas: Canvas, colors: BookColors, top: Float, w: Float, h: Float) {
        val paint = Paint()
        paint.color = colors.ground(.55f, .17f)
        canvas.drawRect(0f, top, w, h, paint)
        paint.color = colors.accent
        canvas.drawRect(0f, top, w, top + h * .012f, paint)
        paintGlyph(canvas, w / 2, top + (h - top) / 2 + h * .006f, w * .46f, mixColor(colors.accent, Color.WHITE, .55f))
    }

    /** The two reels of a cassette: how one tells a tape from a book. */
    private fun paintGlyph(canvas: Canvas, x: Float, y: Float, width: Float, color: Int) {
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = width * .035f
        }
        val r = width * .15f
        canvas.drawRoundRect(RectF(x - width / 2, y - r, x + width / 2, y + r), r, r, line)
        for (side in intArrayOf(-1, 1)) canvas.drawCircle(x + side * (width / 2 - r), y, r * .48f, line)
        canvas.drawLine(x - width * .16f, y + r * .5f, x + width * .16f, y + r * .5f, line)
    }

    private fun paintPlastic(canvas: Canvas, w: Float, h: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // The hinge on the left, and light that falls across the lid
        paint.shader = LinearGradient(
            0f, 0f, w * .12f, 0f, intArrayOf(0x55FFFFFF, 0x14FFFFFF, 0x4A000000, 0x24FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, .3f, .46f, .6f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w * .12f, h, paint)
        paint.shader = LinearGradient(w * .2f, 0f, w, h * .62f, intArrayOf(0x00FFFFFF, 0x33FFFFFF, 0x0DFFFFFF, 0x00FFFFFF), floatArrayOf(.28f, .44f, .5f, .52f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * .012f
        paint.color = 0x4DFFFFFF
        canvas.drawRoundRect(RectF(w * .006f, w * .006f, w - w * .006f, h - w * .006f), w * .02f, w * .02f, paint)
    }
}

@Composable
internal fun rememberTapeLook(book: AudiobookInfo?, widthPx: Int): State<TapeLook?> {
    val context = LocalContext.current.applicationContext
    return produceState(book?.let { TapeLooks.cached(it, widthPx) }, book?.id, book?.coverUri, book?.title, book?.artist, widthPx) {
        value = book?.let { TapeLooks.load(context, it, widthPx) }
    }
}
