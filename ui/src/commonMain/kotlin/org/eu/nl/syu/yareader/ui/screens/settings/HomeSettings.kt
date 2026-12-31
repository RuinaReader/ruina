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

package org.eu.nl.syu.yareader.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.ui.components.ReorderHandle
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.components.rememberListReorder
import org.eu.nl.syu.yareader.ui.components.reorderable
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.HomeLayout
import org.eu.nl.syu.yareader.ui.screens.library.HomePart
import org.jetbrains.compose.resources.stringResource

/** What stands on Home, and in which order. */
@Composable
fun HomeSettings(viewModel: SettingsModel, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val properties by viewModel.properties.collectAsState()
    val saved = properties.getProperty(PropNames.App.HOME_LAYOUT)
    val layout = remember(saved) { HomeLayout.of(saved) }
    val sync by DeviceSync.current.state.collectAsState()
    LaunchedEffect(Unit) { DeviceSync.current.load() }

    fun save(changed: HomeLayout) = viewModel.setSetting(PropNames.App.HOME_LAYOUT, changed.toString())

    val list = rememberLazyListState()
    val reorder = rememberListReorder(list, MOVABLE) { part, target -> save(layout.move(part as HomePart, target as HomePart)) }
    ChapterScreen(
        title = stringResource(Res.string.home_customize),
        onBack = onBack,
        subtitle = stringResource(Res.string.home_customize_summary),
        showIncognitoStrip = showIncognitoStrip,
        state = list
    ) {
        item {
            PartSwitch(layout, HomePart.CurrentBook, onChange = ::save)
            LastBookPreference(viewModel, enabled = layout.shows(HomePart.CurrentBook))
            PartSwitch(
                layout, HomePart.Passage,
                summary = stringResource(Res.string.home_passage_summary),
                enabled = layout.shows(HomePart.CurrentBook),
                onChange = ::save
            )
            PartSwitch(
                layout, HomePart.SyncStatus,
                summary = stringResource(if (sync.isEnabled) Res.string.home_sync_status_summary else Res.string.home_sync_status_off),
                enabled = sync.isEnabled,
                onChange = ::save
            )
        }
        item {
            ChapterSection(stringResource(Res.string.home_below))
            Text(
                text = stringResource(Res.string.home_below_summary),
                modifier = Modifier.padding(horizontal = CHAPTER_MARGIN),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(layout.movable, key = { it }, contentType = { MOVABLE }) { part ->
            val up = stringResource(Res.string.audio_move_up)
            val down = stringResource(Res.string.audio_move_down)
            fun moveBy(places: Int): Boolean {
                val target = layout.movable.getOrNull(layout.movable.indexOf(part) + places) ?: return false
                save(layout.move(part, target))
                return true
            }
            Row(
                modifier = reorderable(reorder, part)
                    .fillMaxWidth()
                    .background(if (reorder.isHeld(part)) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.background)
                    .padding(end = CHAPTER_MARGIN - 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.weight(1f).semantics {
                        customActions = listOf(CustomAccessibilityAction(up) { moveBy(-1) }, CustomAccessibilityAction(down) { moveBy(1) })
                    }
                ) {
                    PartSwitch(
                        layout, part,
                        summary = if (part == HomePart.NewBooks) stringResource(Res.string.home_new_books_summary) else null,
                        onChange = ::save
                    )
                }
                ReorderHandle(reorder, part)
            }
        }
    }
}

/** Whose last book stands on Home. With a single device there is nothing to choose. */
@Composable
internal fun LastBookPreference(viewModel: SettingsModel, enabled: Boolean = true) {
    val properties by viewModel.properties.collectAsState()
    val sync by DeviceSync.current.state.collectAsState()
    LaunchedEffect(Unit) { DeviceSync.current.load() }
    if (!sync.isEnabled) return

    SegmentedPreference(
        title = stringResource(Res.string.home_last_read),
        currentValue = properties.getProperty(PropNames.App.HOME_LAST_READ) ?: PropNames.LastRead.ANYWHERE,
        entries = mapOf(
            PropNames.LastRead.ANYWHERE to stringResource(Res.string.home_last_read_anywhere),
            PropNames.LastRead.HERE to stringResource(Res.string.home_last_read_here)
        ),
        enabled = enabled,
        onValueChange = { viewModel.setSetting(PropNames.App.HOME_LAST_READ, it) }
    )
}

@Composable
private fun PartSwitch(
    layout: HomeLayout,
    part: HomePart,
    summary: String? = null,
    enabled: Boolean = true,
    onChange: (HomeLayout) -> Unit
) {
    SwitchPreference(
        title = stringResource(part.title),
        summary = summary,
        enabled = enabled,
        checked = layout.shows(part),
        onCheckedChange = { onChange(layout.with(part, it)) }
    )
}

private const val MOVABLE = "movable"
