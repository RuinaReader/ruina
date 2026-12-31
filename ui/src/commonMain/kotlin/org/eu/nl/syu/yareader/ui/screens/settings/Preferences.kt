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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.platform.PageScrollbar
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.stringResource

/** The space beside a setting. It is less where the settings are part of a page that has margins itself. */
val PREFERENCE_MARGIN = CHAPTER_MARGIN

/** On a page as wide as this, what is chosen stands beside the name of the setting. */
private val WIDE_PAGE = 520.dp
private val CONTROL_WIDTH = 340.dp

/** One line of a list of settings: what it is, and at the end of the line what it is set to, as in a table of contents. */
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
            .heightIn(min = 52.dp)
            .padding(horizontal = margin, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            if (!summary.isNullOrEmpty()) {
                Text(text = summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (value != null) {
            Text(
                text = value,
                modifier = Modifier.widthIn(max = 180.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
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

/**
 * Inline Material 3 segmented control when every label fits on one line without clipping or wrapping;
 * automatically falls back to a [ListPreference] radio dialog on narrow screens, large fonts, or long translations.
 */
@Composable
fun SegmentedPreference(
    title: String,
    currentValue: String?,
    entries: Map<String, String>,
    summary: String? = null,
    enabled: Boolean = true,
    margin: Dp = PREFERENCE_MARGIN,
    onValueChange: (String) -> Unit
) {
    val list = remember(entries) { entries.toList() }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isWide = maxWidth >= WIDE_PAGE
        val availablePx = with(density) { if (isWide) CONTROL_WIDTH.toPx() else (maxWidth - margin * 2).toPx() }
        // Reserve horizontal padding inside each segment so text never clips or wraps
        val paddingPerSegmentPx = with(density) { 28.dp.toPx() }
        val fitsOnOneLine = remember(list, availablePx, labelStyle, density.fontScale) {
            if (list.size !in 2..4) return@remember false
            val maxPerSegment = availablePx / list.size - paddingPerSegmentPx
            maxPerSegment > 0 && list.all { (_, label) ->
                measurer.measure(label, style = labelStyle, maxLines = 1, softWrap = false).size.width <= maxPerSegment
            }
        }
        if (fitsOnOneLine) {
            val name: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(text = title, style = MaterialTheme.typography.titleMedium)
                    if (!summary.isNullOrEmpty()) {
                        Text(text = summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            val segments: @Composable (Modifier) -> Unit = { modifier ->
                SingleChoiceSegmentedButtonRow(modifier = modifier.height(IntrinsicSize.Min)) {
                    list.forEachIndexed { index, (value, label) ->
                        SegmentedButton(
                            selected = value == currentValue,
                            onClick = { if (enabled) onValueChange(value) },
                            enabled = enabled,
                            shape = SegmentedButtonDefaults.itemShape(index, list.size),
                            icon = {},
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            label = { Text(text = label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }
            val place = Modifier.fillMaxWidth().alpha(if (enabled) 1f else .45f).padding(horizontal = margin, vertical = 8.dp)
            if (isWide) {
                Row(modifier = place, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    name(Modifier.weight(1f))
                    segments(Modifier.width(CONTROL_WIDTH))
                }
            } else {
                Column(modifier = place, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    name(Modifier)
                    segments(Modifier.fillMaxWidth())
                }
            }
        } else {
            ListPreference(
                title = title,
                currentValue = currentValue,
                entries = entries,
                summary = summary,
                enabled = enabled,
                margin = margin,
                onValueChange = onValueChange
            )
        }
    }
}

/** Material 3 slider row showing the formatted value and committing only when dragging ends. */
@Composable
fun SliderPreference(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float? = null,
    formatValue: (Float) -> String,
    summary: String? = null,
    enabled: Boolean = true,
    margin: Dp = PREFERENCE_MARGIN,
    onValueCommit: (Float) -> Unit
) {
    fun snap(raw: Float): Float {
        val clamped = raw.coerceIn(valueRange.start, valueRange.endInclusive)
        if (step == null || step <= 0f) return clamped
        val snapped = valueRange.start + ((clamped - valueRange.start) / step).roundToInt() * step
        return snapped.coerceIn(valueRange.start, valueRange.endInclusive)
    }
    var draft by remember(value) { mutableFloatStateOf(snap(value)) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else .45f)
            .padding(horizontal = margin, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text = title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(text = formatValue(draft), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!summary.isNullOrEmpty()) {
            Text(text = summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = draft,
            onValueChange = { draft = snap(it) },
            onValueChangeFinished = { onValueCommit(draft) },
            valueRange = valueRange,
            enabled = enabled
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
