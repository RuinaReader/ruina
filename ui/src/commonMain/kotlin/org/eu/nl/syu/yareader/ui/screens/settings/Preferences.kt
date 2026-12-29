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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.platform.PageScrollbar
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.stringResource

/** The space beside a setting. It is less where the settings are part of a page that has margins itself. */
val PREFERENCE_MARGIN = CHAPTER_MARGIN

/** One line of a list of settings. Nothing but text: what it is, and what it is set to. */
@Composable
private fun PreferenceRow(
    title: String,
    summary: String?,
    modifier: Modifier,
    enabled: Boolean,
    margin: Dp,
    value: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else .45f)
            .heightIn(min = 60.dp)
            .padding(horizontal = margin, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            if (!summary.isNullOrEmpty()) {
                Text(text = summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (value != null) {
                Text(text = value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        trailing?.invoke()
    }
}

/** @param isHighlighted the summary says what has been chosen. */
@Composable
fun ClickablePreference(
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
    margin: Dp = PREFERENCE_MARGIN,
    isHighlighted: Boolean = false,
    onClick: () -> Unit
) {
    PreferenceRow(
        title, summary.takeUnless { isHighlighted }, Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick), enabled, margin,
        value = summary.takeIf { isHighlighted }
    )
}

@Composable
fun SwitchPreference(
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
    margin: Dp = PREFERENCE_MARGIN,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    PreferenceRow(
        title, summary,
        Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange), enabled, margin
    ) {
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
fun ListPreference(
    title: String,
    currentValue: String?,
    entries: Map<String, String>,
    summary: String? = null,
    enabled: Boolean = true,
    margin: Dp = PREFERENCE_MARGIN,
    onValueChange: (String) -> Unit
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    PreferenceRow(
        title, summary, Modifier.clickable(enabled = enabled, role = Role.Button) { isOpen = true }, enabled, margin,
        value = entries[currentValue] ?: stringResource(Res.string.value_not_set)
    )
    if (isOpen) {
        ChoiceDialog(
            title = title,
            entries = entries,
            current = currentValue,
            onChoose = {
                isOpen = false
                onValueChange(it)
            },
            onDismiss = { isOpen = false }
        )
    }
}

/** One of several values. What is chosen now is in view, however long the list is. */
@Composable
fun ChoiceDialog(
    title: String,
    entries: Map<String, String>,
    current: String?,
    onChoose: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val choices = remember(entries) { entries.toList() }
    val state = rememberLazyListState((choices.indexOfFirst { it.first == current } - 2).coerceAtLeast(0))
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column {
                Text(
                    text = title,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 14.dp),
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Default)
                )
                if (choices.size > 6) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(Modifier.weight(1f, fill = false)) {
                    LazyColumn(state = state, modifier = Modifier.selectableGroup()) {
                        items(choices, key = { it.first }) { (value, label) ->
                            val isCurrent = value == current
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(selected = isCurrent, role = Role.RadioButton) { onChoose(value) }
                                    .heightIn(min = 52.dp)
                                    .padding(horizontal = 24.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = isCurrent, onClick = null)
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    PageScrollbar(state)
                }
                if (choices.size > 6) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End).padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        }
    }
}
