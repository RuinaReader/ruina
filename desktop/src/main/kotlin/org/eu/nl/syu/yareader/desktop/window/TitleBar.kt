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

package org.eu.nl.syu.yareader.desktop.window

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.awt.Cursor
import org.eu.nl.syu.yareader.ui.components.WINDOW_BUTTONS_HEIGHT
import org.eu.nl.syu.yareader.ui.components.WindowButtons
import org.eu.nl.syu.yareader.ui.resources.Res
import org.eu.nl.syu.yareader.ui.resources.window_close
import org.eu.nl.syu.yareader.ui.resources.window_maximize
import org.eu.nl.syu.yareader.ui.resources.window_minimize
import org.eu.nl.syu.yareader.ui.resources.window_restore
import org.jetbrains.compose.resources.stringResource

/** What can be done with the window itself. */
interface WindowActions {
    val isMaximized: Boolean
    fun minimize()
    fun toggleMaximized()
    fun close()

    /** The mouse has taken hold of the window with the left button. */
    fun follow(grip: WindowGrip)
}

/** Each page with what a title bar is there for otherwise. */
@Composable
fun PageAsTitleBar(actions: WindowActions, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().pointerInput(actions) {
            var lastClick: PointerInputChange? = null
            awaitEachGesture {
                // Only what nothing on the page has use for
                val down = awaitFirstDown(pass = PointerEventPass.Final)
                if (down.position.y > TOP.toPx() || !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Final).changes.first()
                    if (change.isConsumed) return@awaitEachGesture
                    if (!change.pressed) break
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop / 2) {
                        lastClick = null
                        actions.follow(WindowGrip.WHOLE)
                        return@awaitEachGesture
                    }
                }
                val isSecond = lastClick?.let {
                    down.uptimeMillis - it.uptimeMillis < viewConfiguration.doubleTapTimeoutMillis &&
                        (down.position - it.position).getDistance() < viewConfiguration.touchSlop
                } == true
                lastClick = if (isSecond) null else down
                if (isSecond) actions.toggleMaximized()
            }
        }
    ) { content() }
}

/** Without a frame, the window still needs an edge: to be told from what is behind it, and to be made larger. */
@Composable
fun WindowEdge(actions: WindowActions) {
    if (actions.isMaximized) return
    Box(Modifier.fillMaxSize().border(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        val across = Modifier.fillMaxWidth().height(EDGE_GRIP)
        val along = Modifier.fillMaxHeight().width(EDGE_GRIP)
        val corner = Modifier.size(CORNER_GRIP)
        Grip(actions, WindowGrip.TOP, Cursor.N_RESIZE_CURSOR, across.align(Alignment.TopCenter))
        Grip(actions, WindowGrip.BOTTOM, Cursor.S_RESIZE_CURSOR, across.align(Alignment.BottomCenter))
        Grip(actions, WindowGrip.LEFT, Cursor.W_RESIZE_CURSOR, along.align(AbsoluteAlignment.CenterLeft))
        Grip(actions, WindowGrip.RIGHT, Cursor.E_RESIZE_CURSOR, along.align(AbsoluteAlignment.CenterRight))
        Grip(actions, WindowGrip.TOP_LEFT, Cursor.NW_RESIZE_CURSOR, corner.align(AbsoluteAlignment.TopLeft))
        Grip(actions, WindowGrip.TOP_RIGHT, Cursor.NE_RESIZE_CURSOR, corner.align(AbsoluteAlignment.TopRight))
        Grip(actions, WindowGrip.BOTTOM_LEFT, Cursor.SW_RESIZE_CURSOR, corner.align(AbsoluteAlignment.BottomLeft))
        Grip(actions, WindowGrip.BOTTOM_RIGHT, Cursor.SE_RESIZE_CURSOR, corner.align(AbsoluteAlignment.BottomRight))
    }
}

@Composable
private fun Grip(actions: WindowActions, grip: WindowGrip, cursor: Int, modifier: Modifier) = Spacer(
    modifier.pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(cursor))).pointerInput(actions, grip) {
        awaitEachGesture {
            awaitFirstDown().consume()
            if (currentEvent.buttons.isPrimaryPressed) actions.follow(grip)
        }
    }
)

/** Beside the top row of each page, in the colours of the page. */
@Composable
fun WindowButtonsRow(buttons: WindowButtons, actions: WindowActions) {
    DisposableEffect(buttons) {
        buttons.width = SIZE * 3 + GAP * 2 + EDGE + PAD * 2
        onDispose { buttons.width = 0.dp }
    }
    val ink = buttons.ink
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
        Row(
            modifier = Modifier.padding(top = 12.dp, end = EDGE)
                // Only to be seen on marbled paper: everywhere else it is the colour that is there
                .background(if (ink == null) MaterialTheme.colorScheme.background.copy(alpha = .82f) else Color.Transparent, CircleShape)
                .padding(PAD),
            horizontalArrangement = Arrangement.spacedBy(GAP)
        ) {
            val color = ink?.copy(alpha = .78f) ?: MaterialTheme.colorScheme.onSurfaceVariant
            WindowButton(stringResource(Res.string.window_minimize), color, actions::minimize) { line(0f, .5f, 1f, .5f, it) }
            WindowButton(stringResource(if (actions.isMaximized) Res.string.window_restore else Res.string.window_maximize), color, actions::toggleMaximized) {
                if (actions.isMaximized) {
                    drawRect(it, Offset(0f, size.height * .25f), Size(size.width * .75f, size.height * .75f), style = Stroke(LINE.toPx()))
                    line(.25f, 0f, 1f, 0f, it)
                    line(1f, 0f, 1f, .75f, it)
                } else drawRect(it, style = Stroke(LINE.toPx()))
            }
            WindowButton(stringResource(Res.string.window_close), color, actions::close, isClose = true) {
                line(0f, 0f, 1f, 1f, it)
                line(1f, 0f, 0f, 1f, it)
            }
        }
    }
}

private fun DrawScope.line(x1: Float, y1: Float, x2: Float, y2: Float, color: Color) =
    drawLine(color, Offset(x1 * size.width, y1 * size.height), Offset(x2 * size.width, y2 * size.height), LINE.toPx(), StrokeCap.Round)

@Composable
private fun WindowButton(label: String, color: Color, onClick: () -> Unit, isClose: Boolean = false, sign: DrawScope.(Color) -> Unit) {
    val mouse = remember { MutableInteractionSource() }
    val isUnderMouse by mouse.collectIsHoveredAsState()
    val ground = if (!isUnderMouse) Color.Transparent else if (isClose) MaterialTheme.colorScheme.error else color.copy(alpha = .14f)
    Box(
        modifier = Modifier.size(SIZE).clip(CircleShape).background(ground).hoverable(mouse)
            .clickable(mouse, null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        val ink = if (isUnderMouse && isClose) MaterialTheme.colorScheme.onError else color
        Box(Modifier.size(SIGN).drawBehind { sign(ink) })
    }
}

private val SIZE = WINDOW_BUTTONS_HEIGHT - 8.dp
private val SIGN = 10.dp
private val LINE = 1.4.dp
private val GAP = 2.dp
private val PAD = 4.dp
private val EDGE = 10.dp

/** As high as the top row of a page. */
private val TOP = 56.dp
private val EDGE_GRIP = 5.dp
private val CORNER_GRIP = 12.dp
