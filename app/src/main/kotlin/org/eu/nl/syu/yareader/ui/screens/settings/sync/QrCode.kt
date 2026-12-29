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

package org.eu.nl.syu.yareader.ui.screens.settings.sync

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.eu.nl.syu.yareader.LocalAppIcon
import org.eu.nl.syu.yareader.core.SRLog
import java.util.concurrent.Executors
import kotlin.math.floor

/**
 * With the icon of the app in the middle. Always dark on light, whatever the theme: many cameras can't read it the other
 * way round.
 */
@Composable
internal fun QrCode(text: String, description: String, modifier: Modifier = Modifier) {
    val code = remember(text) { qrCodeOf(text) }
    val icon = LocalAppIcon.current
    BoxWithConstraints(
        modifier
            .aspectRatio(1f)
            .background(Color.White, RoundedCornerShape(16.dp))
            .padding(20.dp)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // Whole pixels, or there would be thin lines between the squares, which confuse a camera
            val step = floor(size.width / code.width).coerceAtLeast(1f)
            val start = floor((size.width - step * code.width) / 2)
            drawPath(squares(code, step, start), INK)
            for ((x, y) in listOf(0 to 0, code.width - EYE to 0, 0 to code.width - EYE)) drawEye(Offset(start + x * step, start + y * step), step)
        }
        val tile = maxWidth * (holeOf(code.width) - .8f) / code.width.toFloat()
        Box(
            Modifier.size(tile).clip(RoundedCornerShape(percent = 26)).background(colorResource(icon.background)),
            contentAlignment = Alignment.Center
        ) {
            // The drawing has the empty edge of an icon around it
            Image(painterResource(icon.mark), contentDescription = null, modifier = Modifier.requiredSize(tile * 1.45f))
        }
    }
}

/** Level M: up to 15 % may be missing, of which the icon takes a third. */
internal fun qrCodeOf(text: String): BitMatrix = QRCodeWriter().encode(
    text, BarcodeFormat.QR_CODE, 0, 0,
    mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.QR_COMPACT to true)
)

/** How many squares there are on a side of the place for the icon. */
internal fun holeOf(width: Int): Int = (width * .22f).toInt().let { if (it % 2 == width % 2) it else it - 1 }

private fun isInHole(width: Int, x: Int, y: Int): Boolean {
    val from = (width - holeOf(width)) / 2
    return x in from until width - from && y in from until width - from
}

private fun isInEye(width: Int, x: Int, y: Int) = (x < EYE && (y < EYE || y >= width - EYE)) || (x >= width - EYE && y < EYE)

/** Squares that touch become one shape, and its corners are round. */
private fun squares(code: BitMatrix, step: Float, start: Float): Path {
    val width = code.width
    fun isDark(x: Int, y: Int) = x in 0 until width && y in 0 until width && code[x, y] && !isInHole(width, x, y) && !isInEye(width, x, y)
    val path = Path()
    val round = CornerRadius(step / 2)
    for (y in 0 until width) for (x in 0 until width) if (isDark(x, y)) {
        val left = isDark(x - 1, y)
        val right = isDark(x + 1, y)
        val above = isDark(x, y - 1)
        val below = isDark(x, y + 1)
        fun corner(isOpen: Boolean) = if (isOpen) round else CornerRadius.Zero
        path.addRoundRect(
            RoundRect(
                Rect(Offset(start + x * step, start + y * step), Size(step, step)),
                topLeft = corner(!left && !above), topRight = corner(!right && !above), bottomRight = corner(!right && !below), bottomLeft = corner(!left && !below)
            )
        )
    }
    return path
}

/** One of the three corners by which a camera finds the code. */
private fun DrawScope.drawEye(at: Offset, step: Float) {
    drawRoundRect(INK, at + Offset(step / 2, step / 2), Size(step * (EYE - 1), step * (EYE - 1)), CornerRadius(step * 1.9f), Stroke(step))
    drawRoundRect(GOLD, at + Offset(step * 2, step * 2), Size(step * 3, step * 3), CornerRadius(step))
}

private const val EYE = 7

// Darker than the gold of the icon, or a camera would take it for light
private val GOLD = Color(0xFF7A5A17)
private val INK = Color(0xFF1B2438)

/** What the camera sees, until there is a code in it. The corners say where to hold it. */
@Composable
internal fun CodeScanner(modifier: Modifier = Modifier, onBroken: () -> Unit = {}, onRead: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val read by rememberUpdatedState(onRead)
    val broken by rememberUpdatedState(onBroken)
    val view = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    DisposableEffect(owner) {
        val worker = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        var isGone = false
        future.addListener({
            if (isGone) return@addListener
            try {
                val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                val reader = CodeReader()
                analysis.setAnalyzer(worker) { image -> image.use(reader::read)?.let { text -> main.execute { if (!isGone) read(text) } } }
                future.get().unbindAll()
                future.get().bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            } catch (e: Exception) {
                SRLog.create("scanner").error("the camera can't be used", e)
                broken()
            }
        }, main)
        onDispose {
            isGone = true
            if (future.isDone) runCatching { future.get().unbindAll() }
            worker.shutdown()
        }
    }
    Box(modifier.clipToBounds()) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) { drawFrame() }
    }
}

private fun DrawScope.drawFrame() {
    val gap = size.width * .14f
    val arm = size.width * .13f
    val round = 14.dp.toPx()
    val frame = Path()
    for ((x, right) in listOf(gap to 1f, size.width - gap to -1f)) for ((y, down) in listOf(gap to 1f, size.height - gap to -1f)) {
        frame.moveTo(x, y + arm * down)
        frame.lineTo(x, y + round * down)
        frame.quadraticTo(x, y, x + round * right, y)
        frame.lineTo(x + arm * right, y)
    }
    // Light on dark, so that it can be seen on everything
    drawPath(frame, Color.Black.copy(alpha = .45f), style = Stroke(7.dp.toPx(), cap = StrokeCap.Round))
    drawPath(frame, Color.White, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
}

internal class CodeReader {
    private val reader = QRCodeReader()
    private val hints = mapOf(DecodeHintType.TRY_HARDER to true)

    /** The brightness alone is enough. */
    fun read(image: ImageProxy): String? {
        val plane = image.planes[0]
        val bytes = ByteArray(plane.buffer.remaining()).also { plane.buffer.get(it) }
        return read(bytes, plane.rowStride, image.width, image.height)
    }

    fun read(brightness: ByteArray, rowStride: Int, width: Int, height: Int): String? = try {
        val source = PlanarYUVLuminanceSource(brightness, rowStride, height, 0, 0, width, height, false)
        reader.decode(BinaryBitmap(HybridBinarizer(source)), hints).text
    } catch (_: ReaderException) {
        null
    } finally {
        reader.reset()
    }
}
