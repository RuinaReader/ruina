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

package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.reader.ReaderStyleLimits
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.ReadingDefaults
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.platform.PageScrollbar
import org.eu.nl.syu.yareader.ui.platform.wheelToTheSide
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** Paper and ink that go together. */
private enum class Paper(val nameResId: StringResource, val color: Int, val ink: Int) {
    WHITE(Res.string.reader_paper_white, 0xFFFFFF, 0x161616),
    CREAM(Res.string.reader_paper_cream, 0xF8F1E1, 0x2A2319),
    SEPIA(Res.string.reader_paper_sepia, 0xEBDCC0, 0x3A2B1B),
    GREY(Res.string.reader_paper_grey, 0x3B3C40, 0xDCDCDD),
    NIGHT(Res.string.reader_paper_night, 0x15171D, 0xC6C9D1),
    BLACK(Res.string.reader_paper_black, 0x000000, 0xB8B8B8)
}

private val LINE_SPACINGS = listOf(90, 100, 120, 140)
private val MARGINS_DP = listOf(8, 20, 40, 72)

/**
 * What people change about the text, on one page. Everything else is behind [onShowAll].
 */
@Composable
internal fun ReaderTextBasics(
    props: SRProperties,
    fontFaces: List<String>,
    onCommit: (SRProperties.() -> Unit) -> Unit,
    onShowAll: () -> Unit,
    onBack: () -> Unit
) {
    Box(propagateMinConstraints = true) {
        val scroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(Modifier.padding(start = 12.dp, end = 24.dp).offset(y = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
                }
                Text(stringResource(Res.string.reader_text_settings), style = MaterialTheme.typography.titleMedium)
            }
            PaperRow(props, onCommit)
            SizeRow(props, onCommit)
            if (fontFaces.isNotEmpty()) FontRow(props, fontFaces, onCommit)
            val lineSpacing: @Composable (Modifier, Boolean) -> Unit = { place, isInLine ->
                val spacing = props.getInt(PropNames.Engine.PROP_INTERLINE_SPACE, 100)
                ChoiceRow(
                    label = stringResource(Res.string.line_spacing),
                    count = LINE_SPACINGS.size,
                    selected = LINE_SPACINGS.indexOf(spacing),
                    describe = { "${LINE_SPACINGS[it]} %" },
                    onSelect = { onCommit { setInt(PropNames.Engine.PROP_INTERLINE_SPACE, LINE_SPACINGS[it]) } },
                    modifier = place,
                    isInLine = isInLine
                ) { index, color -> drawLines(color, 3.2f + index * 1.5f, 0f) }
            }
            BoxWithConstraints(Modifier.padding(horizontal = 24.dp)) {
                // Next to each other on a phone, the choices would be too narrow to hit
                if (maxWidth >= 480.dp) Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    lineSpacing(Modifier.weight(1f), false)
                    MarginsChoice(props, onCommit, Modifier.weight(1f), isInLine = false)
                } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    lineSpacing(Modifier, true)
                    MarginsChoice(props, onCommit, Modifier, isInLine = true)
                }
            }
            OwnStyleRow(props, onCommit)
            TextButton(onClick = onShowAll, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.padding(end = 10.dp).size(20.dp))
                Text(stringResource(Res.string.reader_all_text_settings))
            }
        }
        PageScrollbar(scroll)
    }
}

@Composable
private fun PaperRow(props: SRProperties, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val color = props.getColor(PropNames.Engine.PROP_BACKGROUND_COLOR, 0xFFFFFF) and 0xFFFFFF
    val isPlain = props.getProperty(PropNames.App.BACKGROUND_IMAGE, SettingsManager.BACKGROUND_NONE.id) ==
        SettingsManager.BACKGROUND_NONE.id
    val scroll = rememberScrollState()
    Row(
        modifier = Modifier.fillMaxWidth().wheelToTheSide(scroll).horizontalScroll(scroll).padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Paper.entries.forEach { paper ->
            val selected = isPlain && color == paper.color
            Column(
                modifier = Modifier
                    .width(64.dp)
                    .selectable(selected = selected, role = Role.RadioButton) {
                        onCommit {
                            setProperty(PropNames.App.BACKGROUND_IMAGE, SettingsManager.BACKGROUND_NONE.id)
                            setColor(PropNames.Engine.PROP_BACKGROUND_COLOR, paper.color)
                            setColor(PropNames.Engine.PROP_FONT_COLOR, paper.ink)
                            setColor(PropNames.Engine.PROP_STATUS_FONT_COLOR, paper.ink)
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(Color(paper.color or 0xFF000000.toInt()))
                        .border(
                            width = if (selected) 3.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            shape = MaterialTheme.shapes.extraSmall
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Aa",
                        color = Color(paper.ink or 0xFF000000.toInt()),
                        style = TextStyle(fontFamily = Literata, fontSize = 24.sp)
                    )
                }
                Text(
                    text = stringResource(paper.nameResId),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SizeRow(props: SRProperties, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val saved = props.getInt(PropNames.Engine.PROP_FONT_SIZE, -1).let { px ->
        if (px > 0) Utils.convertUnits(px.toFloat(), Utils.Units.PX, Utils.Units.PT) else 12f
    }
    var size by remember(saved) {
        mutableFloatStateOf(saved.coerceIn(ReaderStyleLimits.MIN_FONT_SIZE_PT, ReaderStyleLimits.MAX_FONT_SIZE_PT))
    }
    fun apply() = onCommit {
        setInt(PropNames.Engine.PROP_FONT_SIZE, Utils.convertUnits(size, Utils.Units.PT, Utils.Units.PX).roundToInt())
    }

    fun step(by: Float) {
        size = (size + by).coerceIn(ReaderStyleLimits.MIN_FONT_SIZE_PT, ReaderStyleLimits.MAX_FONT_SIZE_PT)
        apply()
    }
    Row(modifier = Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        SizeButton(18f, stringResource(Res.string.reader_smaller_text)) { step(-1f) }
        Slider(
            value = size,
            onValueChange = { size = it },
            // The book is set again for every change, so only when the finger is lifted
            onValueChangeFinished = { apply() },
            valueRange = ReaderStyleLimits.MIN_FONT_SIZE_PT..ReaderStyleLimits.MAX_FONT_SIZE_PT,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { contentDescription = "" }
        )
        SizeButton(30f, stringResource(Res.string.reader_larger_text)) { step(1f) }
    }
}

@Composable
private fun SizeButton(letterSize: Float, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = description, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Text(text = "A", style = TextStyle(fontFamily = Literata, fontSize = letterSize.sp))
    }
}

@Composable
private fun FontRow(props: SRProperties, fontFaces: List<String>, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val current = props.getProperty(PropNames.Engine.PROP_FONT_FACE, "")
    // The font that is in use and those of the app come first; the list of a device can be long
    val sorted = remember(fontFaces) { fontFaces.sortedBy { if (it == current) 0 else if (it in ReaderFonts.names) 1 else 2 } }
    val row = rememberLazyListState()
    LazyRow(
        state = row,
        modifier = Modifier.wheelToTheSide(row),
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(sorted, key = { it }) { face ->
            FilterChip(
                selected = face == current,
                onClick = { onCommit { setProperty(PropNames.Engine.PROP_FONT_FACE, face) } },
                label = {
                    val family = remember(face) { AppServices.current.pageFont(face) }
                    Text(text = face, style = TextStyle(fontFamily = family, fontSize = 16.sp), maxLines = 1)
                }
            )
        }
    }
}

@Composable
private fun MarginsChoice(props: SRProperties, onCommit: (SRProperties.() -> Unit) -> Unit, modifier: Modifier, isInLine: Boolean) {
    val density = LocalPageDensity.current ?: LocalDensity.current
    val values = remember(density) { MARGINS_DP.map { ReadingDefaults.nearestMargin(with(density) { it.dp.roundToPx() }) } }
    val left = props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_LEFT, 10)
    val right = props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_RIGHT, 10)
    ChoiceRow(
        label = stringResource(Res.string.reader_margins),
        count = values.size,
        selected = if (left == right) values.indexOf(left) else -1,
        describe = { "${MARGINS_DP[it]}" },
        onSelect = { index ->
            onCommit {
                setInt(PropNames.Engine.PROP_PAGE_MARGIN_LEFT, values[index])
                setInt(PropNames.Engine.PROP_PAGE_MARGIN_RIGHT, values[index])
                val vertical = ReadingDefaults.verticalMargin(values[index])
                setInt(PropNames.Engine.PROP_PAGE_MARGIN_TOP, vertical)
                setInt(PropNames.Engine.PROP_PAGE_MARGIN_BOTTOM, vertical)
            }
        },
        modifier = modifier,
        isInLine = isInLine
    ) { index, color -> drawLines(color, 4.4f, index * 2.3f) }
}

/** Many books bring their own fonts and spacing, and then choosing others seems to do nothing. */
@Composable
private fun OwnStyleRow(props: SRProperties, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val isOn = props.getBool(PropNames.Document.PROP_PER_DOC_EMBEDDED_STYLES, true)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = isOn, role = Role.Switch) { checked ->
                onCommit { setBool(PropNames.Document.PROP_PER_DOC_EMBEDDED_STYLES, checked) }
            }
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(Res.string.reader_own_style), style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(Res.string.reader_own_style_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = isOn, onCheckedChange = null)
    }
}

/** A few choices that are easier to draw than to name. */
@Composable
private fun ChoiceRow(
    label: String,
    count: Int,
    selected: Int,
    describe: (Int) -> String,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    isInLine: Boolean = false,
    draw: DrawScope.(Int, Color) -> Unit
) {
    val choices: @Composable (Modifier) -> Unit = { place ->
        Row(place, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (index in 0 until count) {
                val isSelected = index == selected
                val ink = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                        .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(index) }
                        .semantics { contentDescription = "$label: ${describe(index)}" }
                        .drawBehind { draw(index, ink) }
                )
            }
        }
    }
    val name: @Composable (Modifier) -> Unit = {
        Text(text = label, modifier = it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (isInLine) Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        name(Modifier.weight(1f))
        choices(Modifier.weight(2.4f))
    } else Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        name(Modifier)
        choices(Modifier)
    }
}

/** Lines of text: [gap] between them and [inset] at both sides, in dp. */
private fun DrawScope.drawLines(color: Color, gap: Float, inset: Float) {
    val width = 24.dp.toPx() - inset.dp.toPx() * 2
    val thickness = 2.dp.toPx()
    val step = thickness + gap.dp.toPx()
    val count = 4
    val top = (size.height - step * (count - 1) - thickness) / 2
    for (i in 0 until count) {
        val length = if (i == count - 1) width * .6f else width
        drawRect(color, Offset((size.width - width) / 2, top + i * step), Size(length, thickness))
    }
}
