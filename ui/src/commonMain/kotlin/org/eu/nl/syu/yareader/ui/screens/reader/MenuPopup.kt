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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.ui.components.LocalWindowButtons
import org.eu.nl.syu.yareader.ui.platform.isForMenu

/** Where the mouse was pressed last, for a menu that opens there. */
internal class LastPress {
    private var at = Offset.Zero
    private var time = Long.MIN_VALUE / 2

    /** @return null if the menu wasn't asked for with the mouse */
    fun recent(): Offset? = at.takeIf { Utils.uptime() - time < 1000 }

    /** Sees each press before anything else does. */
    fun follow(onMenuPress: () -> Unit): Modifier = Modifier.pointerInput(this) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Press) continue
                at = event.changes.first().position
                time = Utils.uptime()
                if (event.buttons.isForMenu) {
                    event.changes.forEach { it.consume() }
                    onMenuPress()
                }
            }
        }
    }
}

/**
 * The menu of the reader where there is a mouse: it opens at the pointer, wherever that is.
 *
 * @param page what it shows now, the menu or one of its submenus
 * @param at null for the upper right corner, where its button is
 * @param onMove it was asked for again somewhere else
 * @param onSecondClick this was opened by the first click of two. It is closed again
 */
@Composable
internal fun MenuPopup(
    isOpen: Boolean,
    page: Any,
    at: Offset?,
    onDismiss: () -> Unit,
    onMove: (Offset) -> Unit,
    onSecondClick: () -> Unit,
    content: @Composable () -> Unit
) {
    // Longer than it is open: it still has to go
    var isThere by remember { mutableStateOf(false) }
    if (!isOpen && !isThere) return

    val isAnimated = AppServices.current.areAnimationsOn
    val shown = remember { Animatable(if (isAnimated) .3f else 1f) }
    LaunchedEffect(isOpen, at) {
        if (isOpen) {
            isThere = true
            if (isAnimated && shown.value == 1f) shown.snapTo(.3f)
            shown.animateTo(1f, tween(OPEN_MILLIS))
        } else {
            if (isAnimated) shown.animateTo(0f, tween(CLOSE_MILLIS))
            isThere = false
        }
    }
    val dismiss by rememberUpdatedState(onDismiss)
    val clickAgain by rememberUpdatedState(onSecondClick)
    val move by rememberUpdatedState(onMove)
    var place by remember { mutableStateOf(IntOffset.Zero to IntOffset.Zero) }
    // The block below only begins to run at the first movement of the mouse, that is too late to look at the clock
    val opened = remember { Utils.uptime() }
    val firstClick by rememberUpdatedState(at)
    val focus = remember { FocusRequester() }
    // Those of the window lie over everything, also over this
    val hasButtonsAbove = (LocalWindowButtons.current?.width ?: 0.dp) > 0.dp
    // What had it is gone when another page is shown
    LaunchedEffect(page) { focus.requestFocus() }

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            val near = NEAR.toPx()
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type != PointerEventType.Press) continue
                    val point = event.changes.first().position
                    val (from, to) = place
                    val isOutside = point.x < from.x || point.y < from.y || point.x > to.x || point.y > to.y
                    when {
                        event.buttons.isForMenu -> if (isOutside) move(point)
                        Utils.uptime() - opened < SECOND_CLICK_MILLIS && firstClick?.let { (it - point).getDistance() < near } == true -> {
                            dismiss()
                            clickAgain()
                        }
                        isOutside -> dismiss()
                        else -> continue
                    }
                    event.changes.forEach { it.consume() }
                }
            }
        }
    ) {
        var origin by remember { mutableStateOf(TransformOrigin(0f, 0f)) }
        Surface(
            modifier = Modifier
                .layout { measurable, limits ->
                    val gap = GAP.roundToPx()
                    val highest = if (hasButtonsAbove) TOP.roundToPx() else gap
                    val menu = measurable.measure(limits.copy(minWidth = 0, minHeight = 0, maxWidth = limits.maxWidth - 2 * gap, maxHeight = limits.maxHeight - highest - gap))
                    val point = at ?: Offset(limits.maxWidth.toFloat(), TOP.toPx())
                    val x = point.x.roundToInt()
                    val y = point.y.roundToInt()
                    // To the other side of the pointer if there is no room for it on this one
                    val left = (if (x + menu.width + gap <= limits.maxWidth) x else x - menu.width).coerceIn(gap, (limits.maxWidth - menu.width - gap).coerceAtLeast(gap))
                    val top = y.coerceIn(highest, (limits.maxHeight - menu.height - gap).coerceAtLeast(highest))
                    place = IntOffset(left, top) to IntOffset(left + menu.width, top + menu.height)
                    origin = TransformOrigin(((x - left) / menu.width.toFloat()).coerceIn(0f, 1f), ((y - top) / menu.height.toFloat()).coerceIn(0f, 1f))
                    layout(limits.maxWidth, limits.maxHeight) { menu.place(left, top) }
                }
                .graphicsLayer {
                    alpha = shown.value
                    scaleX = .92f + .08f * shown.value
                    scaleY = scaleX
                    transformOrigin = origin
                }
                .semantics { isTraversalGroup = true }
                .focusRequester(focus)
                // The keys that open it. Enter is for what is selected in it
                .onKeyEvent {
                    val isMenuKey = it.key == Key.M || it.key == Key.F10 || it.key == Key.Menu
                    if (isMenuKey && it.type == KeyEventType.KeyDown) dismiss()
                    isMenuKey
                }
                .focusProperties { onExit = { if (isOpen) cancelFocusChange() } }
                .focusable()
                .width(WIDTH),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 12.dp
        ) {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalPageDensity provides density,
                LocalDensity provides Density(density.density * SCALE, density.fontScale),
                content = content
            )
        }
    }
}

private val WIDTH = 540.dp
private const val SCALE = 1.12f
private val GAP = 8.dp

/** Two clicks further apart are not a double click. */
private val NEAR = 8.dp

/** Below the bar of the reader. */
private val TOP = 56.dp
private const val OPEN_MILLIS = 110
private const val CLOSE_MILLIS = 80
