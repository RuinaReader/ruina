/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.ui.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/** Lets the user drag the items of one [contentType] in a list to other places. */
internal class ListReorder(
    private val list: LazyListState,
    private val contentType: Any,
    private val onMove: (key: Any, target: Any) -> Unit
) {
    private var held by mutableStateOf<Any?>(null)
    // How far the finger has carried the item away from its present place in the list
    private var offset by mutableFloatStateOf(0f)

    fun isHeld(key: Any): Boolean = held == key

    internal val carried: Float get() = offset
    internal val isActive: Boolean get() = held != null

    internal fun hold(key: Any) {
        offset = 0f
        held = key
    }

    internal fun drag(by: Float) {
        offset += by
        settle()
    }

    internal fun letGo() {
        held = null
        offset = 0f
    }

    /** Changes places with the neighbour as soon as the item covers more than half of it. */
    private fun settle() {
        val key = held ?: return
        val shown = list.layoutInfo.visibleItemsInfo
        val item = shown.firstOrNull { it.key == key } ?: return
        val middle = item.offset + offset + item.size / 2f
        val other = shown.firstOrNull { it.key != key && it.contentType == contentType && middle > it.offset && middle < it.offset + it.size } ?: return
        val isDown = other.index > item.index
        val isPast = if (isDown) middle > other.offset + other.size / 2f else middle < other.offset + other.size / 2f
        if (!isPast) return
        // The list keeps its first item in place, and must not follow it when that is the one that moves
        val first = list.firstVisibleItemIndex
        val firstOffset = list.firstVisibleItemScrollOffset
        onMove(key, other.key)
        offset += item.offset - if (isDown) other.offset + other.size - item.size else other.offset
        list.requestScrollToItem(first, firstOffset)
    }

    /** Scrolls on while the item is held near the top or the bottom. */
    internal suspend fun follow() {
        while (held != null) {
            withFrameNanos { }
            val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == held } ?: continue
            val top = item.offset + offset
            val room = list.layoutInfo.viewportEndOffset
            val by = when {
                top < room * .12f -> -14f
                top + item.size > room * .9f -> 14f
                else -> continue
            }
            offset += list.scrollBy(by)
            settle()
        }
    }
}

@Composable
internal fun rememberListReorder(list: LazyListState, contentType: Any, onMove: (key: Any, target: Any) -> Unit): ListReorder {
    val move by rememberUpdatedState(onMove)
    val reorder = remember(list, contentType) { ListReorder(list, contentType) { key, target -> move(key, target) } }
    LaunchedEffect(reorder.isActive) { reorder.follow() }
    return reorder
}

/** For the whole item: it follows the finger, and the others make room. */
internal fun LazyItemScope.reorderable(reorder: ListReorder, key: Any): Modifier =
    if (reorder.isHeld(key)) Modifier.zIndex(1f).graphicsLayer { translationY = reorder.carried } else Modifier.animateItem()

@Composable
internal fun ReorderHandle(reorder: ListReorder, key: Any, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(48.dp).pointerInput(reorder, key) {
            detectDragGestures(onDragStart = { reorder.hold(key) }, onDragEnd = reorder::letGo, onDragCancel = reorder::letGo) { change, by ->
                change.consume()
                reorder.drag(by.y)
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Outlined.DragHandle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
