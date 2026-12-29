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

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.reader.ReaderActionRegistry
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.reader.nameResId
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val BACK = ReaderActionRegistry.PAGE_UP.id
private val NEXT = ReaderActionRegistry.PAGE_DOWN.id
private val MENU = ReaderActionRegistry.READER_MENU.id
private val STYLE = ReaderActionRegistry.STYLE.id
private const val NO_ACTION = "NONE"

/** Ways to hold a book, as what the nine parts of a page do from the upper left to the lower right. */
private enum class TapPreset(val title: StringResource, val zones: List<String>) {
    Sides(Res.string.tap_preset_sides, listOf(BACK, STYLE, NEXT, BACK, MENU, NEXT, BACK, NEXT, NEXT)),
    OneHand(Res.string.tap_preset_one_hand, listOf(BACK, BACK, BACK, NEXT, MENU, NEXT, NEXT, NEXT, NEXT)),
    Mirrored(Res.string.tap_preset_mirrored, listOf(NEXT, STYLE, BACK, NEXT, MENU, BACK, NEXT, NEXT, BACK))
}

/** What most people want is one tap away. Everything else is chosen part by part in [TapActionsEditor]. */
@Composable
fun TapPresets(viewModel: SettingsModel, modifier: Modifier = Modifier) {
    val properties by viewModel.properties.collectAsState()
    val zones = (0..8).map { properties.getProperty(getTapZonePropName(it, SettingsManager.PressOrTapType.NORMAL)) ?: NO_ACTION }
    Row(modifier = modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
        for (preset in TapPreset.entries) {
            val isSelected = zones == preset.zones
            Column(
                modifier = Modifier.weight(1f, fill = false).widthIn(max = 120.dp).selectable(isSelected, role = Role.RadioButton) {
                    preset.zones.forEachIndexed { zone, action -> viewModel.setSetting(getTapZonePropName(zone, SettingsManager.PressOrTapType.NORMAL), action) }
                },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val colors = MaterialTheme.colorScheme
                Canvas(Modifier.padding(horizontal = 10.dp).fillMaxWidth().aspectRatio(.78f)) {
                    val corner = CornerRadius(5.dp.toPx())
                    clipPath(Path().apply { addRoundRect(RoundRect(size.toRect(), corner)) }) {
                        drawRect(colors.surfaceContainerLow)
                        drawZones(preset.zones, colors)
                    }
                    val width = (if (isSelected) 3.dp else 1.dp).toPx()
                    drawRoundRect(
                        if (isSelected) colors.primary else colors.outlineVariant,
                        Offset(width / 2, width / 2), Size(size.width - width, size.height - width), corner, style = Stroke(width)
                    )
                }
                Text(
                    text = stringResource(preset.title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** The color says which way it goes; what does nothing is left as paper. */
private fun zoneColor(action: String, colors: ColorScheme): Color = when (action) {
    NEXT -> colors.primaryContainer
    BACK -> colors.tertiaryContainer
    NO_ACTION -> Color.Transparent
    else -> colors.surfaceContainerHighest
}

private fun DrawScope.drawZones(zones: List<String>, colors: ColorScheme) {
    val width = size.width / 3
    val height = size.height / 3
    // A little more than its place, or thin gaps show between them
    zones.forEachIndexed { zone, action ->
        drawRect(zoneColor(action, colors), Offset(width * (zone % 3), height * (zone / 3)), Size(width + 1f, height + 1f))
    }
}

/** A page of a book, divided into the parts that can be tapped. What does the same looks like one piece. */
@Composable
fun TapActionsEditor(
    viewModel: SettingsModel,
    type: SettingsManager.PressOrTapType,
    modifier: Modifier = Modifier
) {
    val properties by viewModel.properties.collectAsState()
    val actions = ReaderActionRegistry.AVAILABLE_ACTIONS.associate { it.id to stringResource(it.nameResId) }
    val zones = (0..8).map { properties.getProperty(getTapZonePropName(it, type)) ?: NO_ACTION }
    var selectedZone by rememberSaveable { mutableIntStateOf(-1) }

    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val colors = MaterialTheme.colorScheme
        Surface(
            modifier = Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(.78f),
            shape = MaterialTheme.shapes.extraSmall,
            color = colors.surfaceContainerLow,
            shadowElevation = 3.dp
        ) {
            Column(
                modifier = Modifier.drawBehind {
                    drawZones(zones, colors)
                    val dashes = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 6.dp.toPx()))
                    val width = size.width / 3
                    val height = size.height / 3
                    val line = colors.onSurface.copy(alpha = .16f)
                    for (i in 1..2) {
                        drawLine(line, Offset(width * i, 0f), Offset(width * i, size.height), 1.dp.toPx(), pathEffect = dashes)
                        drawLine(line, Offset(0f, height * i), Offset(size.width, height * i), 1.dp.toPx(), pathEffect = dashes)
                    }
                }
            ) {
                for (row in 0..2) {
                    Row(modifier = Modifier.weight(1f)) {
                        for (column in 0..2) {
                            val zone = row * 3 + column
                            val action = zones[zone]
                            TapZone(
                                name = stringResource(getTapZoneNameResId(zone)),
                                action = actions[action] ?: action,
                                icon = zoneIcon(action),
                                isUsed = action != NO_ACTION,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                onClick = { selectedZone = zone }
                            )
                        }
                    }
                }
            }
        }
    }

    if (selectedZone in 0..8) {
        val property = getTapZonePropName(selectedZone, type)
        ChoiceDialog(
            title = stringResource(getTapZoneNameResId(selectedZone)).substringAfter(": ").replaceFirstChar { it.uppercase() },
            // What is wanted most often first
            entries = actions.toList().sortedBy { (id, _) -> OFTEN.indexOf(id).let { if (it < 0) OFTEN.size else it } }.toMap(),
            current = zones[selectedZone],
            onChoose = {
                viewModel.setSetting(property, it)
                selectedZone = -1
            },
            onDismiss = { selectedZone = -1 }
        )
    }
}

private val OFTEN = listOf(NEXT, BACK, MENU, STYLE, ReaderActionRegistry.TOC.id, NO_ACTION)

private fun zoneIcon(action: String): ImageVector? = when (action) {
    NEXT, ReaderActionRegistry.PAGE_DOWN_10.id -> Icons.AutoMirrored.Filled.ArrowForward
    BACK, ReaderActionRegistry.PAGE_UP_10.id -> Icons.AutoMirrored.Filled.ArrowBack
    MENU -> Icons.Filled.Menu
    STYLE -> Icons.Outlined.TextFormat
    ReaderActionRegistry.TOC.id -> Icons.AutoMirrored.Outlined.FormatListBulleted
    ReaderActionRegistry.OPTIONS.id -> Icons.Outlined.Tune
    ReaderActionRegistry.TOGGLE_FULLSCREEN.id -> Icons.Outlined.Fullscreen
    ReaderActionRegistry.BOOKMARKS.id -> Icons.Outlined.Bookmarks
    ReaderActionRegistry.SEARCH.id -> Icons.Outlined.Search
    ReaderActionRegistry.TOGGLE_DAY_NIGHT.id -> Icons.Outlined.Bedtime
    ReaderActionRegistry.BOOK_INFO.id -> Icons.Outlined.Info
    else -> null
}

@Composable
private fun TapZone(name: String, action: String, icon: ImageVector?, isUsed: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ink = if (isUsed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .55f)
    Column(
        modifier = modifier
            .clickable(role = Role.Button, onClick = onClick)
            .padding(6.dp)
            .clearAndSetSemantics { contentDescription = "$name, $action" },
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = ink)
        Text(
            text = action,
            style = TextStyle(fontFamily = Literata, fontSize = 14.sp, lineHeight = 17.sp, textAlign = TextAlign.Center),
            color = ink,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun getTapZonePropName(zone: Int, type: SettingsManager.PressOrTapType): String {
    val prefix = PropNames.App.TAP_ZONE_ACTIONS_TAP_BASE
    return when (type) {
        SettingsManager.PressOrTapType.NORMAL -> "$prefix$zone"
        SettingsManager.PressOrTapType.LONG -> "${prefix}long.$zone"
        SettingsManager.PressOrTapType.DOUBLE -> "${prefix}double.$zone"
    }
}

private fun getTapZoneNameResId(zone: Int): StringResource = when (zone) {
    0 -> Res.string._1_upper_left
    1 -> Res.string._2_middle_top
    2 -> Res.string._3_upper_right
    3 -> Res.string._4_middle_left
    4 -> Res.string._5_screen_center
    5 -> Res.string._6_middle_right
    6 -> Res.string._7_lower_left
    7 -> Res.string._8_middle_bottom
    8 -> Res.string._9_lower_right
    else -> Res.string.stub
}
