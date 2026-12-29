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

package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlin.math.pow
import kotlinx.coroutines.delay
import org.eu.nl.syu.yareader.ui.icons.Icons
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Shows the [open] picture on top of the page. Its buttons hide themselves. */
@Composable
fun PictureView(open: OpenPicture, onSave: () -> Unit, onClose: () -> Unit) {
    var areButtonsShown by remember(open) { mutableStateOf(true) }
    LaunchedEffect(open.uses) { areButtonsShown = true }
    LaunchedEffect(open.uses, areButtonsShown) {
        delay(BUTTONS_MILLIS)
        areButtonsShown = false
    }
    var isTouched by remember { mutableStateOf(false) }
    val close by rememberUpdatedState(onClose)
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(
            Modifier.fillMaxSize()
                .testTag(PICTURE)
                .onSizeChanged { open.putInto(it.toSize()) }
                .pointerInput(open) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.first()
                            isTouched = change.type == PointerType.Touch
                            if (event.type == PointerEventType.Scroll) open.zoomBy(WHEEL_STEP.pow(-change.scrollDelta.y), change.position)
                        }
                    }
                }
                .pointerInput(open) {
                    detectTapGestures(
                        onTap = { areButtonsShown = !areButtonsShown },
                        onDoubleTap = { open.zoomIn(it) },
                        // A mouse often stays still before it moves something
                        onLongPress = { if (isTouched) close() }
                    )
                }
                .pointerInput(open) {
                    detectTransformGestures { middle, way, zoom, _ ->
                        if (zoom != 1f) open.zoomBy(zoom, middle)
                        open.moveBy(way)
                    }
                }
        ) {
            drawRect(BEHIND)
            val place = open.place ?: return@Canvas
            withTransform({
                translate(place.corner.x, place.corner.y)
                scale(place.scale, place.scale, Offset.Zero)
            }) { drawImage(open.picture, dstSize = IntSize(open.picture.width, open.picture.height), filterQuality = FilterQuality.Medium) }
        }
        if (areButtonsShown) PictureButtons(open, onSave, onClose)
    }
}

/** One narrow bar, so that there is room for the picture. */
@Composable
private fun PictureButtons(open: OpenPicture, onSave: () -> Unit, onClose: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().navigationBarsPadding().padding(20.dp), contentAlignment = Alignment.BottomCenter) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = 6.dp) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ImageTool(Icons.Outlined.ZoomOut, Res.string.zoom_out_image, open::zoomOut)
                ImageTool(Icons.Outlined.ZoomIn, Res.string.zoom_in_image) { open.zoomIn() }
                ImageTool(Icons.Outlined.FitScreen, Res.string.zoom_to_fit, open::fit)
                ImageTool(Icons.Outlined.PhotoSizeSelectActual, Res.string.zoom_image_100, open::showOriginal)
                VerticalDivider(modifier = Modifier.height(24.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ImageTool(Icons.Outlined.SaveAlt, Res.string.save_image, onSave)
                ImageTool(Icons.Outlined.Close, Res.string.close_image, onClose)
            }
        }
    }
}

@Composable
private fun ImageTool(icon: ImageVector, label: StringResource, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, contentDescription = stringResource(label)) }
}

/** By which tests find it. */
const val PICTURE = "picture"

private const val BUTTONS_MILLIS = 3000L
private const val WHEEL_STEP = 1.2f
private val BEHIND = Color(0xFF202020)
