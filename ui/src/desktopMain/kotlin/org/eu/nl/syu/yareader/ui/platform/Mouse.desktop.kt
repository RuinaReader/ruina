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
package org.eu.nl.syu.yareader.ui.platform

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.v2.ScrollbarAdapter
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import java.awt.Cursor
import kotlin.math.abs
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

actual val hasMouse = true

actual fun Modifier.wheelToTheSide(state: ScrollableState): Modifier = pointerInput(state) {
    var rest = 0f
    coroutineScope {
        val steps = Channel<Unit>(Channel.CONFLATED)
        launch {
            for (step in steps) while (abs(rest) >= .5f) {
                withFrameNanos { }
                val part = rest * WHEEL_SHARE
                rest = if (abs(part) < .5f || state.dispatchRawDelta(part) == 0f) 0f else rest - part
            }
        }
        awaitPointerEventScope {
            while (true) {
                // Before the page that this row is on
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val turned = event.changes.firstOrNull()?.scrollDelta?.takeIf { event.type == PointerEventType.Scroll && it.x == 0f } ?: continue
                if (turned.y > 0 && !state.canScrollForward || turned.y < 0 && !state.canScrollBackward || turned.y == 0f) continue
                event.changes.forEach { it.consume() }
                rest += turned.y * WHEEL_LINE.toPx()
                steps.trySend(Unit)
            }
        }
    }
}

actual val sidewaysPointer: PointerIcon = PointerIcon(Cursor(Cursor.E_RESIZE_CURSOR))

private val WHEEL_LINE = 72.dp

/** Of the way that is left, with each picture of the screen. */
private const val WHEEL_SHARE = .3f

@Composable
actual fun BoxScope.PageScrollbar(state: ScrollState) = Bar(rememberScrollbarAdapter(state))

@Composable
actual fun BoxScope.PageScrollbar(state: LazyListState) = Bar(rememberScrollbarAdapter(state))

@Composable
actual fun BoxScope.PageScrollbar(state: LazyGridState) = Bar(rememberScrollbarAdapter(state))

@Composable
private fun BoxScope.Bar(adapter: ScrollbarAdapter) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    VerticalScrollbar(
        adapter = adapter,
        // Beside a list that is as high as its lines, it must not ask for more
        modifier = Modifier.matchParentSize().wrapContentWidth(Alignment.End).padding(vertical = 4.dp, horizontal = 3.dp),
        style = ScrollbarStyle(
            minimalHeight = 40.dp, thickness = 8.dp, shape = CircleShape, hoverDurationMillis = 200,
            unhoverColor = color.copy(alpha = .28f), hoverColor = color.copy(alpha = .6f)
        )
    )
}
