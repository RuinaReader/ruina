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
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.ui.platform.hasMouse
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.stringResource

/**
 * A panel of the reader that comes from below, in front of the page.
 *
 * Not the sheet of Material: on Android that is a window of its own, which takes a tenth of a second before anything can
 * be seen of it, and with a mouse its wheel drags the sheet down instead of scrolling what is in it.
 *
 * @param isPageSeen the page isn't darkened, because it shows what is done here
 * @param onSecondClick this was opened by the first click of two. It is closed again
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PanelSheet(
    isOpen: Boolean,
    onDismiss: () -> Unit,
    hasHandle: Boolean = false,
    isPageSeen: Boolean = false,
    onSecondClick: () -> Unit = {},
    content: @Composable () -> Unit
) {
    // Longer than it is open: it still has to go
    var isThere by remember { mutableStateOf(false) }
    if (!isOpen && !isThere) return

    val isAnimated = AppServices.current.areAnimationsOn
    // A part of it is there at once
    val hidden = remember { Animatable(if (isAnimated) FIRST_HIDDEN else 0f) }
    var height by remember { mutableStateOf(0) }
    LaunchedEffect(isOpen) {
        if (isOpen) {
            isThere = true
            if (isAnimated) hidden.animateTo(0f, tween(OPEN_MILLIS, easing = OPENING)) else hidden.snapTo(0f)
        } else {
            if (isAnimated) hidden.animateTo(1f, tween(CLOSE_MILLIS, easing = FastOutLinearInEasing))
            isThere = false
        }
    }

    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    val clickAgain by rememberUpdatedState(onSecondClick)
    fun drag(by: Float) {
        if (height > 0) scope.launch(start = CoroutineStart.UNDISPATCHED) { hidden.snapTo((hidden.value + by / height).coerceIn(0f, 1f)) }
    }

    val fling = with(LocalDensity.current) { FLING.toPx() }
    fun letGo(velocity: Float) {
        if (velocity > fling || velocity > -fling && hidden.value > MOST_HIDDEN) dismiss()
        else scope.launch { hidden.animateTo(0f, tween(OPEN_MILLIS, easing = OPENING)) }
    }

    val follower = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y >= 0 || hidden.value <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                val used = -min(-available.y, hidden.value * height)
                drag(used)
                return Offset(0f, used)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0 || source != NestedScrollSource.UserInput) return Offset.Zero
                drag(available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (hidden.value <= 0f) return Velocity.Zero
                letGo(available.y)
                return available
            }
        }
    }

    // Not in the block below: that only begins to run at the first movement of the mouse
    val opened = remember { Utils.uptime() }
    Box(
        modifier = Modifier.fillMaxSize().then(if (hasMouse) Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (Utils.uptime() - opened < SECOND_CLICK_MILLIS) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type != PointerEventType.Press || Utils.uptime() - opened >= SECOND_CLICK_MILLIS) continue
                    event.changes.forEach { it.consume() }
                    dismiss()
                    clickAgain()
                    break
                }
            }
        } else Modifier),
        contentAlignment = Alignment.BottomCenter
    ) {
        val close = stringResource(Res.string.close)
        Box(
            Modifier.fillMaxSize()
                .drawBehind { if (!isPageSeen) drawRect(SCRIM, alpha = SCRIM.alpha * (1f - hidden.value)) }
                .pointerInput(Unit) { detectTapGestures { dismiss() } }
                .semantics {
                    contentDescription = close
                    onClick {
                        dismiss()
                        true
                    }
                }
        )
        val focus = remember { FocusRequester() }
        // The keys are for the panel, and not for the page behind it
        LaunchedEffect(Unit) { focus.requestFocus() }
        Surface(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
                .layout { measurable, limits ->
                    val panel = measurable.measure(limits.copy(minHeight = 0, maxHeight = (limits.maxHeight * MOST_HEIGHT).roundToInt()))
                    layout(panel.width, panel.height) { panel.place(0, 0) }
                }
                .widthIn(max = if (hasMouse) MOUSE_WIDTH else BottomSheetDefaults.SheetMaxWidth)
                .fillMaxWidth()
                .onSizeChanged { height = it.height }
                .graphicsLayer { translationY = hidden.value * size.height }
                .then(
                    if (hasMouse) Modifier else Modifier.nestedScroll(follower)
                        .draggable(rememberDraggableState(::drag), Orientation.Vertical, onDragStopped = { letGo(it) })
                )
                .semantics { isTraversalGroup = true }
                .focusRequester(focus)
                .focusProperties { onExit = { if (isOpen) cancelFocusChange() } }
                .focusable(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = BottomSheetDefaults.ContainerColor
        ) {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalPageDensity provides density,
                LocalDensity provides if (hasMouse) Density(density.density * MOUSE_SCALE, density.fontScale) else density
            ) {
                Column(
                    Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (hasHandle) {
                        // Nothing to take hold of with a mouse
                        if (hasMouse) Box(Modifier.padding(top = 22.dp)) else BottomSheetDefaults.DragHandle()
                    }
                    content()
                }
            }
        }
    }
}

/** That of the page: what is in a panel can be larger. */
internal val LocalPageDensity = compositionLocalOf<Density?> { null }

private val SCRIM = Color.Black.copy(alpha = .32f)
private val FLING = 700.dp

// Windows are wide, and further away than a phone
private val MOUSE_WIDTH = 860.dp
private const val MOUSE_SCALE = 1.2f

// So that it can be seen what it lies on
private const val MOST_HEIGHT = .9f
private const val FIRST_HIDDEN = .55f
private const val MOST_HIDDEN = .35f
private const val OPEN_MILLIS = 170
private const val CLOSE_MILLIS = 110
internal const val SECOND_CLICK_MILLIS = 260L
private val OPENING = CubicBezierEasing(.1f, .8f, .2f, 1f)
