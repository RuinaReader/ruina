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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import org.eu.nl.syu.yareader.ui.components.besideWindowButtonsHeight
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.ui.platform.timeAgo
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlin.math.ceil

private const val MINUTE = 60_000L

/**
 * Which other device had something new last, and when. The app can't know more than that: another app
 * carries the files. Nothing is shown while the sync is off.
 */
@Composable
fun SyncStatus(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val state by DeviceSync.current.state.collectAsState()
    if (!state.isEnabled) return
    val device = state.devices.maxByOrNull { it.updatedAt }
    val hasProblem = state.problem != null
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val needsClock = !hasProblem && device != null
    val now by produceState(System.currentTimeMillis(), device, needsClock, lifecycle) {
        if (!needsClock) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val current = System.currentTimeMillis()
                value = current
                val age = (current - device.updatedAt).coerceAtLeast(0L)
                delay(
                    when {
                        age < 2 * MINUTE -> MINUTE / 2
                        age < 60 * MINUTE -> MINUTE
                        age < 24 * 60 * MINUTE -> 15 * MINUTE
                        else -> 60 * MINUTE
                    }
                )
            }
        }
    }
    val text = when {
        hasProblem -> stringResource(Res.string.sync_status_problem)
        device == null -> stringResource(Res.string.sync_status_alone)
        else -> stringResource(Res.string.sync_status_device, device.name, agoText(device.updatedAt, now))
    }
    val description = stringResource(Res.string.sync_status_description, text)
    // Finishes its turn: most exchanges are over at once
    val turn = remember { Animatable(0f) }
    LaunchedEffect(state.isRunning) {
        if (state.isRunning) {
            while (true) turn.animateTo(turn.value + 360f, tween(900, easing = LinearEasing))
        } else {
            turn.animateTo(ceil(turn.value / 360f) * 360f, tween(500))
            turn.snapTo(0f)
        }
    }
    Surface(
        modifier = modifier.minimumInteractiveComponentSize(),
        shape = CircleShape,
        // Lies on the marbled paper, like the way back on other screens
        color = MaterialTheme.colorScheme.background.copy(alpha = .82f),
        contentColor = if (hasProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Row(
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onOpen)
                .semantics(mergeDescendants = true) { contentDescription = description }
                .heightIn(min = besideWindowButtonsHeight(32.dp))
                .padding(start = 10.dp, end = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (hasProblem) Icons.Outlined.SyncProblem else Icons.Outlined.Sync,
                contentDescription = null,
                modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = -turn.value }
            )
            Text(
                text = text,
                modifier = Modifier.widthIn(max = 220.dp).clearAndSetSemantics {},
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun agoText(time: Long, now: Long): String =
    if (now - time < MINUTE) stringResource(Res.string.sync_status_now)
    else timeAgo(time, now)
