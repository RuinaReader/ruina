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

package org.eu.nl.syu.yareader.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

data class AppStatusBarItem(
    val key: String,
    val icon: ImageVector,
    val textResId: StringResource,
    val actionResId: StringResource? = null
)

object AppStatusBarCoordinator {
    private val _items = MutableStateFlow<List<AppStatusBarItem>>(emptyList())
    val items: StateFlow<List<AppStatusBarItem>> = _items.asStateFlow()

    private fun updateItem(key: String, item: AppStatusBarItem?) {
        val current = _items.value.associateBy { it.key }.toMutableMap()
        if (item == null) current.remove(key) else current[key] = item
        _items.value = current.values.sortedBy { it.key }
    }

    fun setIncognito(enabled: Boolean) {
        updateItem(
            "incognito",
            if (enabled) AppStatusBarItem("incognito", Icons.Outlined.VisibilityOff, Res.string.incognito_mode) else null
        )
    }

    fun setLogging(enabled: Boolean) {
        updateItem(
            "logging",
            if (enabled) AppStatusBarItem("logging", Icons.Outlined.BugReport, Res.string.logging_enabled) else null
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppStatusBar(items: List<AppStatusBarItem>, modifier: Modifier = Modifier) {
    val log = SRLog.create("AppStatusBar")
    Surface(
        modifier = modifier.statusBarsPadding(),
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                items.forEachIndexed { index, item ->
                    log.debug("Rendering status bar item: ${item.key} with index ${index}")
                    if (index > 0) {
                        WavyVerticalDivider(modifier = Modifier.padding(horizontal = 8.dp))
                    }

                    if (item.actionResId == null) {
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    text = stringResource(item.textResId),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                Icon(imageVector = item.icon, contentDescription = null)
                            },
                            shape = RoundedCornerShape(999.dp),
                            border = null
                        )
                    } else {
                        FilterChip(
                            selected = true,
                            onClick = {},
                            label = {
                                Text(
                                    text = stringResource(item.textResId),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                Icon(imageVector = item.icon, contentDescription = null)
                            },
                            shape = RoundedCornerShape(999.dp),
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.surface,
                                selectedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        }
    }
}