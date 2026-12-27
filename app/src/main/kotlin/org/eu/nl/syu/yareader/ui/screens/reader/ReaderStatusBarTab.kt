/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2026 YAReader Contributors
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

import android.graphics.Typeface
import android.os.Build
import android.view.View
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.reader.ReaderStyleLimits
import org.eu.nl.syu.yareader.reader.StatusBarItem
import org.eu.nl.syu.yareader.reader.StatusBarLayout
import org.eu.nl.syu.yareader.reader.StatusBarSlot
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager
import java.text.NumberFormat
import kotlin.math.roundToInt

/** Where the bar is, as the engine counts it: not at all, above the text or below it. */
private val POSITIONS = listOf(R.string.status_bar_off, R.string.top, R.string.bottom)
private const val POSITION_TOP = 1
private const val POSITION_BOTTOM = 2

/** Nobody can tell finer steps apart. */
private const val THICKNESS_STEP = 25

@get:StringRes
private val StatusBarSlot.nameResId: Int
    get() = when (this) {
        StatusBarSlot.LEFT -> R.string.left
        StatusBarSlot.CENTER -> R.string.status_bar_center
        StatusBarSlot.RIGHT -> R.string.right
    }

@get:StringRes
private val StatusBarItem.nameResId: Int
    get() = when (this) {
        StatusBarItem.TITLE -> R.string.status_title
        StatusBarItem.AUTHOR -> R.string.author
        StatusBarItem.CHAPTER -> R.string.status_bar_chapter
        StatusBarItem.PAGE -> R.string.status_bar_page
        StatusBarItem.PERCENT -> R.string.status_bar_percent
        StatusBarItem.CHAPTER_LEFT -> R.string.status_bar_chapter_left
        StatusBarItem.CLOCK -> R.string.status_time
        StatusBarItem.BATTERY -> R.string.status_battery
        StatusBarItem.BATTERY_PERCENT -> R.string.status_battery_percent
    }

/** What the status bar of the page shows, where, and how large it is. */
@Composable
internal fun ReaderStatusBarTab(
    props: SRProperties,
    fontFaces: List<String>,
    onCommit: (SRProperties.() -> Unit) -> Unit
) {
    val position = props.getInt(PropNames.Engine.PROP_STATUS_LINE, 1).coerceIn(POSITIONS.indices)
    val layout = StatusBarLayout.from(props::getProperty)
    val hasLine = props.getBool(PropNames.Engine.PROP_STATUS_PROGRESS_LINE, true)
    var slot by rememberSaveable { mutableStateOf(StatusBarSlot.CENTER) }

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ChoiceButtons(
            labels = POSITIONS.map { stringResource(it) },
            selected = position,
            onSelect = { onCommit { setInt(PropNames.Engine.PROP_STATUS_LINE, it) } }
        )
        if (position == 0) return@Column

        // The sheet is in front of a bar at the bottom of the page
        BarPreview(props, layout, isLineAbove = position == POSITION_BOTTOM, hasLine = hasLine, slot = slot, onSelect = { slot = it })
        ChoiceButtons(
            labels = StatusBarSlot.entries.map { stringResource(it.nameResId) },
            selected = slot.ordinal,
            onSelect = { slot = StatusBarSlot.entries[it] }
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusBarItem.entries.forEach { item ->
                FilterChip(
                    selected = item in layout[slot],
                    onClick = {
                        onCommit { layout.toggled(item, slot).toProperties().forEach { (key, value) -> setProperty(key, value) } }
                    },
                    label = { Text(stringResource(item.nameResId)) }
                )
            }
        }
        if (position == POSITION_TOP && layout.center.isNotEmpty() && hasCameraInTheMiddle(LocalView.current)) {
            LabeledSwitch(
                label = stringResource(R.string.status_bar_beside_camera),
                checked = props.getBool(PropNames.Engine.PROP_STATUS_BESIDE_CAMERA, true)
            ) { checked -> onCommit { setBool(PropNames.Engine.PROP_STATUS_BESIDE_CAMERA, checked) } }
        }
        if (StatusBarItem.CLOCK in layout) {
            LabeledSwitch(
                label = stringResource(R.string.status_bar_12_hours),
                checked = props.getBool(PropNames.Engine.PROP_SHOW_TIME_12HOURS, false)
            ) { checked -> onCommit { setBool(PropNames.Engine.PROP_SHOW_TIME_12HOURS, checked) } }
        }
        LabeledSwitch(label = stringResource(R.string.status_bar_progress_line), checked = hasLine) { checked ->
            onCommit { setBool(PropNames.Engine.PROP_STATUS_PROGRESS_LINE, checked) }
        }
        if (hasLine) {
            LabeledSwitch(
                label = stringResource(R.string.status_chapter_marks),
                checked = props.getBool(PropNames.Engine.PROP_STATUS_CHAPTER_MARKS, true)
            ) { checked -> onCommit { setBool(PropNames.Engine.PROP_STATUS_CHAPTER_MARKS, checked) } }
            LabeledSwitch(
                label = stringResource(R.string.status_bar_progress_ribbon),
                checked = props.getBool(PropNames.Engine.PROP_STATUS_PROGRESS_RIBBON, true)
            ) { checked -> onCommit { setBool(PropNames.Engine.PROP_STATUS_PROGRESS_RIBBON, checked) } }
        }
        Sizes(props, hasLine, onCommit)
        if (fontFaces.isNotEmpty()) {
            val face = props.getProperty(PropNames.Engine.PROP_STATUS_FONT_FACE, "")
            LabeledEnumSelector(
                label = stringResource(R.string.font_face),
                selectedIndex = fontFaces.indexOf(face),
                labels = fontFaces,
                onSelect = { onCommit { setProperty(PropNames.Engine.PROP_STATUS_FONT_FACE, fontFaces[it]) } }
            )
        }
    }
}

/** As the engine sees it. Only there the bar has to go around it: from a camera at the side it keeps clear anyway. */
private fun hasCameraInTheMiddle(view: View): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val width = view.rootView.width
    return view.display?.cutout?.boundingRects.orEmpty().any {
        it.top <= 0 && it.right >= width / 3 && it.left <= width * 2 / 3
    }
}

@Composable
private fun Sizes(props: SRProperties, hasLine: Boolean, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val number = remember {
        NumberFormat.getNumberInstance(SettingsManager.activeLang.locale).apply { maximumFractionDigits = 1 }
    }
    val fontSize = Utils.convertUnits(
        props.getInt(PropNames.Engine.PROP_STATUS_FONT_SIZE, 0).toFloat(), Utils.Units.PX, Utils.Units.PT
    )
    SizeSlider(
        label = stringResource(R.string.status_bar_text_size),
        value = fontSize,
        range = ReaderStyleLimits.MIN_STATUS_FONT_SIZE_PT..ReaderStyleLimits.MAX_STATUS_FONT_SIZE_PT,
        describe = { stringResource(R.string.format_font_size_str_pt, number.format(it)) },
        onSet = {
            val px = Utils.convertUnits(it, Utils.Units.PT, Utils.Units.PX).roundToInt()
            onCommit { setInt(PropNames.Engine.PROP_STATUS_FONT_SIZE, px) }
        }
    )
    PercentSlider(
        R.string.status_bar_thickness, PropNames.Engine.PROP_STATUS_THICKNESS,
        ReaderStyleLimits.STATUS_THICKNESS_PERCENT, props, onCommit
    )
    if (hasLine) {
        PercentSlider(
            R.string.status_bar_line_thickness, PropNames.Engine.PROP_STATUS_LINE_THICKNESS,
            ReaderStyleLimits.STATUS_LINE_THICKNESS_PERCENT, props, onCommit
        )
    }
    val maxMargin = with(LocalDensity.current) { ReaderStyleLimits.MAX_STATUS_MARGIN_DP.dp.toPx() }
    SizeSlider(
        label = stringResource(R.string.status_bar_side_margin),
        value = props.getInt(PropNames.Engine.PROP_STATUS_MARGIN_SIDE, 0).toFloat(),
        range = 0f..maxMargin,
        describe = { stringResource(R.string.format_number_px, it.roundToInt()) },
        onSet = { onCommit { setInt(PropNames.Engine.PROP_STATUS_MARGIN_SIDE, it.roundToInt()) } }
    )
}

@Composable
private fun PercentSlider(
    @StringRes labelResId: Int,
    property: String,
    range: IntRange,
    props: SRProperties,
    onCommit: (SRProperties.() -> Unit) -> Unit
) {
    fun rounded(value: Float) = (value / THICKNESS_STEP).roundToInt() * THICKNESS_STEP
    SizeSlider(
        label = stringResource(labelResId),
        value = props.getInt(property, 100).toFloat(),
        range = range.first.toFloat()..range.last.toFloat(),
        describe = { stringResource(R.string.format_number_percent, rounded(it)) },
        onSet = { onCommit { setInt(property, rounded(it)) } }
    )
}

/** The pages may have to be made again for another size, so it is only [onSet] when the finger is lifted. */
@Composable
private fun SizeSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    describe: @Composable (Float) -> String,
    onSet: (Float) -> Unit
) {
    var shown by remember(value) { mutableFloatStateOf(value.coerceIn(range)) }
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = label, style = MaterialTheme.typography.labelLarge)
            Text(
                text = describe(shown),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = shown,
            onValueChange = { shown = it },
            onValueChangeFinished = { onSet(shown) },
            valueRange = range,
            modifier = Modifier.semantics { contentDescription = label }
        )
    }
}

@Composable
private fun ChoiceButtons(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        labels.forEachIndexed { index, label ->
            SegmentedButton(
                selected = index == selected,
                onClick = { onSelect(index) },
                shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                label = { Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            )
        }
    }
}

/** The bar on the paper of the book, with the part that is being changed marked. */
@Composable
private fun BarPreview(
    props: SRProperties,
    layout: StatusBarLayout,
    isLineAbove: Boolean,
    hasLine: Boolean,
    slot: StatusBarSlot,
    onSelect: (StatusBarSlot) -> Unit
) {
    val paper = Color(props.getColor(PropNames.Engine.PROP_BACKGROUND_COLOR, 0xFFFFFF))
    val textColor = props.getColor(PropNames.Engine.PROP_FONT_COLOR, 0)
    val ink = Color(props.getColor(PropNames.Engine.PROP_STATUS_FONT_COLOR, textColor))
    val accent = MaterialTheme.colorScheme.primary
    val face = props.getProperty(PropNames.Engine.PROP_STATUS_FONT_FACE, "")
    val context = LocalContext.current
    val family = remember(face) { ReaderFonts.sample(context, face) ?: FontFamily(Typeface.create(face, Typeface.NORMAL)) }
    val isTwelveHours = props.getBool(PropNames.Engine.PROP_SHOW_TIME_12HOURS, false)

    val hasRibbon = props.getBool(PropNames.Engine.PROP_STATUS_PROGRESS_RIBBON, true)

    val line = @Composable {
        if (hasLine) {
            Spacer(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(8.dp).drawBehind {
                    val stroke = 1.5.dp.toPx()
                    val read = size.width * .33f
                    val top = (size.height - stroke) / 2
                    drawRect(ink.copy(alpha = .28f), Offset(0f, top), Size(size.width, stroke))
                    drawRect(ink.copy(alpha = .7f), Offset(0f, top), Size(read, stroke))
                    if (hasRibbon) drawPath(ribbon(Offset(read, 0f), Size(4.dp.toPx(), size.height)), accent)
                }
            )
        }
    }
    Column(
        // The buttons below say the same
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraSmall)
            .background(paper)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.extraSmall)
            .padding(vertical = 6.dp)
            .clearAndSetSemantics { }
    ) {
        if (isLineAbove) line()
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
            StatusBarSlot.entries.forEach { part ->
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(if (part == slot) accent.copy(alpha = .16f) else Color.Transparent)
                        .clickable { onSelect(part) }
                        .height(36.dp)
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(
                        8.dp,
                        when (part) {
                            StatusBarSlot.LEFT -> Alignment.Start
                            StatusBarSlot.CENTER -> Alignment.CenterHorizontally
                            StatusBarSlot.RIGHT -> Alignment.End
                        }
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    layout[part].forEach { item ->
                        if (item == StatusBarItem.BATTERY) {
                            BatterySample(ink)
                        } else {
                            Text(
                                text = sampleOf(item, isTwelveHours),
                                modifier = Modifier.weight(1f, fill = false),
                                color = ink.copy(alpha = .82f),
                                style = TextStyle(fontFamily = family, fontSize = 13.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        if (!isLineAbove) line()
    }
}

@Composable
private fun sampleOf(item: StatusBarItem, isTwelveHours: Boolean): String = when (item) {
    StatusBarItem.PAGE -> "58 / 174"
    StatusBarItem.PERCENT -> "33%"
    StatusBarItem.CHAPTER_LEFT -> stringResource(R.string.status_bar_chapter_left_format).replace("%d", "9")
    StatusBarItem.CLOCK -> if (isTwelveHours) "9:45" else "21:45"
    StatusBarItem.BATTERY_PERCENT -> "78%"
    else -> stringResource(item.nameResId)
}

@Composable
private fun BatterySample(ink: Color) {
    Spacer(
        modifier = Modifier.size(width = 16.dp, height = 8.dp).drawBehind {
            val color = ink.copy(alpha = .82f)
            val stroke = 1.dp.toPx()
            val pole = 1.dp.toPx()
            val body = Size(size.width - pole, size.height)
            drawRoundRect(
                color, Offset(stroke / 2, stroke / 2), Size(body.width - stroke, body.height - stroke),
                CornerRadius(2.dp.toPx()), Stroke(stroke)
            )
            drawRect(color, Offset(stroke * 2, stroke * 2), Size((body.width - stroke * 4) * .78f, body.height - stroke * 4))
            drawRect(color, Offset(body.width, body.height * .3f), Size(pole, body.height * .4f))
        }
    )
}

/** Hangs from the middle of its upper edge. */
private fun ribbon(top: Offset, size: Size) = Path().apply {
    val left = top.x - size.width / 2
    moveTo(left, top.y)
    lineTo(left + size.width, top.y)
    lineTo(left + size.width, top.y + size.height)
    lineTo(top.x, top.y + size.height - size.width * .45f)
    lineTo(left, top.y + size.height)
    close()
}
