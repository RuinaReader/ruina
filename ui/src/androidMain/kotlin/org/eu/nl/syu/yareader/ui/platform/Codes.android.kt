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

package org.eu.nl.syu.yareader.ui.platform

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PersistableBundle
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executors
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.ui.screens.settings.sync.CodeReader

@Composable
actual fun rememberCodeCamera(onAnswered: () -> Unit): CodeCamera? {
    val context = LocalContext.current
    val camera = remember(context) { PhoneCamera(context) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        camera.look()
        onAnswered()
    }
    camera.onAsk = { launcher.launch(Manifest.permission.CAMERA) }
    // It may be allowed in Android's settings meanwhile
    LifecycleResumeEffect(camera) {
        camera.look()
        onPauseOrDispose { }
    }
    return camera
}

private class PhoneCamera(private val context: Context) : CodeCamera {
    var onAsk: () -> Unit = {}
    override var isAllowed by mutableStateOf(false)
        private set

    init {
        look()
    }

    fun look() {
        isAllowed = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    override fun ask() = onAsk()

    override fun openSettings() = context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))

    @Composable
    override fun Picture(modifier: Modifier, onBroken: () -> Unit, onRead: (String) -> Unit) = CodeScanner(modifier, onBroken, onRead)
}

/** It isn't shown in the notice of the clipboard. */
actual fun secretClip(text: String): ClipEntry = ClipEntry(ClipData.newPlainText("Ruina", text).apply {
    description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
})

actual suspend fun textIn(clipboard: Clipboard): String? = clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()

@Composable
actual fun StayAwake(onGone: () -> Unit) {
    val view = LocalView.current
    val context = LocalContext.current
    val gone by rememberUpdatedState(onGone)
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            if (context.findActivity()?.isChangingConfigurations != true) gone()
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = this as? Activity ?: (this as? ContextWrapper)?.baseContext?.findActivity()

private fun CodeReader.read(image: ImageProxy): String? {
    val plane = image.planes[0]
    val bytes = ByteArray(plane.buffer.remaining()).also { plane.buffer.get(it) }
    return read(bytes, plane.rowStride, image.width, image.height)
}

/** What the camera sees, until there is a code in it. The corners say where to hold it. */
@Composable
private fun CodeScanner(modifier: Modifier, onBroken: () -> Unit, onRead: (String) -> Unit) {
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
                analysis.setAnalyzer(worker) { image -> image.use { reader.read(it) }?.let { text -> main.execute { if (!isGone) read(text) } } }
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
