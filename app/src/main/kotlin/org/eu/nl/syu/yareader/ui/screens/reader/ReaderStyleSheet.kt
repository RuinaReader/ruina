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

package org.eu.nl.syu.yareader.ui.screens.reader

import android.graphics.Color
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.IconButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.eu.nl.syu.yareader.engine.CREngineNGBinding
import org.eu.nl.syu.yareader.dictionary.LanguagesRegistry
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.ReadingDefaults
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.eu.nl.syu.yareader.reader.ReaderStyleLimits
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.core.Utils
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.core.graphics.toColorInt

@Composable
fun ReaderStyleSheet(
    initialProps: SRProperties,
    bookLanguage: String,
    onApplyProps: (SRProperties) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var props by remember(initialProps) { mutableStateOf(SRProperties(initialProps)) }

    fun commit(change: SRProperties.() -> Unit) {
        val next = SRProperties(props)
        change(next)
        val changes = next.diff(props)
        props = next
        if (changes.isNotEmpty()) onApplyProps(changes)
    }

    var showAll by rememberSaveable { mutableStateOf(false) }
    val fontFaces = rememberFontFaces()
    if (!showAll) {
        ReaderTextBasics(props = props, fontFaces = fontFaces, onCommit = ::commit, onShowAll = { showAll = true })
        return
    }

    val tabs = listOf(
        R.string.reader_tab_colors, R.string.reader_tab_font, R.string.reader_margins, R.string.reader_tab_rendering,
        R.string.reader_tab_header, R.string.language, R.string.reader_tab_document
    )
    // Not so high that the page can't be seen
    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.45f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { showAll = false }, modifier = Modifier.padding(start = 8.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTab,
                modifier = Modifier.weight(1f),
                containerColor = ComposeColor.Transparent,
                edgePadding = 4.dp,
                divider = {}
            ) {
                tabs.forEachIndexed { index, nameResId ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(stringResource(nameResId)) },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Box(modifier = Modifier.weight(1f).padding(start = 24.dp, top = 12.dp, end = 24.dp)) {
            when (selectedTab) {
                0 -> CommonTab(props = props, onCommit = ::commit)
                1 -> FontTab(props = props, onCommit = ::commit)
                2 -> IndentsTab(props = props, onCommit = ::commit)
                3 -> OtherTab(props = props, onCommit = ::commit)
                4 -> HeaderTab(props = props, onCommit = ::commit)
                5 -> LanguageTab(props = props, bookLanguage = bookLanguage, onCommit = ::commit)
                6 -> DocumentTab(props = props, onCommit = ::commit)
            }
        }
    }
}

@Composable
private fun rememberFontFaces(): List<String> = remember {
    val engine = ReaderEngineObjectsAccessor.leaseEngineObjects()
    try {
        engine.crEngineNGBinding?.getFontFaceList()?.toList().orEmpty()
    } finally {
        ReaderEngineObjectsAccessor.releaseEngineObject(engine)
    }
}

@Composable
private fun CommonTab(props: SRProperties, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val context = LocalContext.current
    val number = remember { java.text.NumberFormat.getNumberInstance(SettingsManager.activeLang.locale) }
    number.minimumFractionDigits = 0
    number.maximumFractionDigits = 1

    val fontFace = props.getProperty(PropNames.Engine.PROP_FONT_FACE, "")
    val fontSizePx = props.getInt(PropNames.Engine.PROP_FONT_SIZE, -1)
    val fontSizePt = fontSizePt(fontSizePx, 12f)
    val weight = props.getInt(PropNames.Engine.PROP_FONT_BASE_WEIGHT, 400)
    val weightSuffix = if (weight == 400) "" else ", ${weightName(weight, context)}"
    val desc = stringResource(R.string.format_font_spec, fontFace, number.format(fontSizePt)) + weightSuffix

    val currentTextColor = props.getColor(PropNames.Engine.PROP_FONT_COLOR, 0)
    val currentBackgroundColor = props.getColor(PropNames.Engine.PROP_BACKGROUND_COLOR, 0xFFFFFF)
    val backgroundId = props.getProperty(PropNames.App.BACKGROUND_IMAGE, SettingsManager.BACKGROUND_NONE.id)
    val useImageBackground = backgroundId != SettingsManager.BACKGROUND_NONE.id

    val backgrounds = remember { Utils.getAvailableTextures(context) }

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState())
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(text = desc, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = stringResource(R.string.size), modifier = Modifier.width(96.dp))
            TextStepper(
                valueText = stringResource(R.string.format_font_size_str_pt, number.format(fontSizePt)),
                onDecrease = {
                    var sizePx = props.getInt(PropNames.Engine.PROP_FONT_SIZE, -1)
                    if (sizePx == -1) {
                        sizePx = Utils.convertUnits(12f, Utils.Units.PT, Utils.Units.PX).toInt()
                    }
                    val sizePt = Utils.convertUnits(sizePx.toFloat(), Utils.Units.PX, Utils.Units.PT)
                    if (sizePt > ReaderStyleLimits.MIN_FONT_SIZE_PT) {
                        onCommit { setInt(PropNames.Engine.PROP_FONT_SIZE, sizePx - 1) }
                    }
                },
                onIncrease = {
                    var sizePx = props.getInt(PropNames.Engine.PROP_FONT_SIZE, -1)
                    if (sizePx == -1) {
                        sizePx = Utils.convertUnits(12f, Utils.Units.PT, Utils.Units.PX).toInt()
                    }
                    val sizePt = Utils.convertUnits(sizePx.toFloat(), Utils.Units.PX, Utils.Units.PT)
                    if (sizePt < ReaderStyleLimits.MAX_FONT_SIZE_PT) {
                        onCommit { setInt(PropNames.Engine.PROP_FONT_SIZE, sizePx + 1) }
                    }
                }
            )
        }

        LabeledPalette(
            label = stringResource(R.string.text_color),
            selectedColor = currentTextColor
        ) { color ->
            onCommit {
                setColor(PropNames.Engine.PROP_FONT_COLOR, color)
                setColor(PropNames.Engine.PROP_STATUS_FONT_COLOR, color)
            }
        }

        HorizontalDivider()

        Text(text = stringResource(R.string.background_style), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !useImageBackground,
                onClick = {
                    onCommit { setProperty(PropNames.App.BACKGROUND_IMAGE, SettingsManager.BACKGROUND_NONE.id) }
                },
                label = { Text(stringResource(R.string.solid_color)) }
            )
            FilterChip(
                selected = useImageBackground,
                onClick = {
                    val fallback = backgrounds.firstOrNull()?.id ?: SettingsManager.BACKGROUND_NONE.id
                    onCommit { setProperty(PropNames.App.BACKGROUND_IMAGE, fallback) }
                },
                label = { Text(stringResource(R.string.image)) }
            )
        }

        if (useImageBackground) {
            val selectedIdx = backgrounds.indexOfFirst { it.id == backgroundId }.coerceAtLeast(0)
            val labels = backgrounds.map {
                it.name ?: if (it.nameResId != 0) stringResource(it.nameResId) else it.id
            }
            LabeledEnumSelector(
                label = stringResource(R.string.background_image),
                selectedIndex = selectedIdx,
                labels = labels,
                onSelect = { idx ->
                    if (idx in backgrounds.indices) {
                        onCommit { setProperty(PropNames.App.BACKGROUND_IMAGE, backgrounds[idx].id) }
                    }
                }
            )
        } else {
            LabeledPalette(
                label = stringResource(R.string.solid_color),
                selectedColor = currentBackgroundColor
            ) { color ->
                onCommit { setColor(PropNames.Engine.PROP_BACKGROUND_COLOR, color) }
            }
        }
    }
}

@Composable
private fun FontTab(props: SRProperties, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val context = LocalContext.current
    val number = remember { java.text.NumberFormat.getNumberInstance(SettingsManager.activeLang.locale) }
    number.minimumFractionDigits = 0
    number.maximumFractionDigits = 1

    val engineAcc = remember { ReaderEngineObjectsAccessor.leaseEngineObjects() }
    val fontFaces = remember(engineAcc) {
        val faces = engineAcc.crEngineNGBinding?.getFontFaceList() ?: emptyArray()
        ReaderEngineObjectsAccessor.releaseEngineObject(engineAcc)
        faces.toList()
    }

    val fontFace = props.getProperty(PropNames.Engine.PROP_FONT_FACE, "")
    val fontSizePx = props.getInt(PropNames.Engine.PROP_FONT_SIZE, -1)
    val fontSizePt = fontSizePt(fontSizePx, 12f)
    val selectedFontIndex = fontFaces.indexOf(fontFace).coerceAtLeast(0)

    val fontWeight = props.getInt(PropNames.Engine.PROP_FONT_BASE_WEIGHT, 400)
    val nativeWeights = remember(fontFace) { CREngineNGBinding.getAvailableFontWeight(fontFace).toList() }
    val synthWeights = remember { CREngineNGBinding.getAvailableSynthFontWeight().toList() }
    val mergedWeights = remember(nativeWeights, synthWeights) {
        val merged = ArrayList<Int>()
        var synthIdx = 0
        var prevWeight = 0
        for (weight in nativeWeights) {
            var j = synthIdx
            while (j < synthWeights.size) {
                val synth = synthWeights[j]
                if (synth < weight) {
                    if (synth > prevWeight) {
                        merged.add(synth)
                    }
                } else {
                    break
                }
                j++
            }
            synthIdx = j
            merged.add(weight)
            prevWeight = weight
        }
        for (j in synthIdx until synthWeights.size) {
            if (nativeWeights.isEmpty() || synthWeights[j] > nativeWeights.last()) {
                merged.add(synthWeights[j])
            }
        }
        if (merged.isEmpty()) {
            merged.add(400)
        }
        merged
    }
    val weightLabels = mergedWeights.map { weight ->
        val named = weightName(weight, context)
        if (!nativeWeights.contains(weight)) {
            "$weight ($named, ${stringResource(R.string.font_weight_fake)})"
        } else {
            "$weight ($named)"
        }
    }
    val selectedWeightIndex = mergedWeights.indexOf(fontWeight).let { if (it >= 0) it else 0 }

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LabeledEnumSelector(
            label = stringResource(R.string.font_face),
            selectedIndex = selectedFontIndex,
            labels = if (fontFaces.isEmpty()) listOf(fontFace) else fontFaces,
            onSelect = { idx ->
                if (idx in fontFaces.indices) {
                    onCommit { setProperty(PropNames.Engine.PROP_FONT_FACE, fontFaces[idx]) }
                }
            }
        )

        var sliderFontPt by remember(fontSizePt) {
            mutableFloatStateOf(
                fontSizePt.coerceIn(ReaderStyleLimits.MIN_FONT_SIZE_PT, ReaderStyleLimits.MAX_FONT_SIZE_PT)
            )
        }
        Text(text = stringResource(R.string.size), style = MaterialTheme.typography.labelLarge)
        Slider(
            value = sliderFontPt,
            onValueChange = {
                sliderFontPt = it
                onCommit {
                    setInt(
                        PropNames.Engine.PROP_FONT_SIZE,
                        Utils.convertUnits(it, Utils.Units.PT, Utils.Units.PX).roundToInt()
                    )
                }
            },
            valueRange = ReaderStyleLimits.MIN_FONT_SIZE_PT..ReaderStyleLimits.MAX_FONT_SIZE_PT
        )
        TextStepper(
            valueText = stringResource(R.string.format_font_size_str_pt, number.format(fontSizePt)),
            onDecrease = {
                var sizePx = props.getInt(PropNames.Engine.PROP_FONT_SIZE, -1)
                if (sizePx == -1) {
                    sizePx = Utils.convertUnits(12f, Utils.Units.PT, Utils.Units.PX).toInt()
                }
                if (Utils.convertUnits(sizePx.toFloat(), Utils.Units.PX, Utils.Units.PT) > ReaderStyleLimits.MIN_FONT_SIZE_PT) {
                    onCommit { setInt(PropNames.Engine.PROP_FONT_SIZE, sizePx - 1) }
                }
            },
            onIncrease = {
                var sizePx = props.getInt(PropNames.Engine.PROP_FONT_SIZE, -1)
                if (sizePx == -1) {
                    sizePx = Utils.convertUnits(12f, Utils.Units.PT, Utils.Units.PX).toInt()
                }
                if (Utils.convertUnits(sizePx.toFloat(), Utils.Units.PX, Utils.Units.PT) < ReaderStyleLimits.MAX_FONT_SIZE_PT) {
                    onCommit { setInt(PropNames.Engine.PROP_FONT_SIZE, sizePx + 1) }
                }
            }
        )

        LabeledEnumSelector(
            label = stringResource(R.string.default_font_weight),
            selectedIndex = selectedWeightIndex,
            labels = weightLabels,
            onSelect = { idx ->
                if (idx in mergedWeights.indices) {
                    onCommit { setInt(PropNames.Engine.PROP_FONT_BASE_WEIGHT, mergedWeights[idx]) }
                }
            }
        )

        LabeledSwitch(
            label = stringResource(R.string.kerning),
            checked = props.getBool(PropNames.Engine.PROP_FONT_KERNING_ENABLED, true)
        ) { checked ->
            onCommit { setBool(PropNames.Engine.PROP_FONT_KERNING_ENABLED, checked) }
        }

        LabeledSwitch(
            label = stringResource(R.string.hanging_punctuation),
            checked = props.getBool(PropNames.Engine.PROP_FLOATING_PUNCTUATION, true)
        ) { checked ->
            onCommit { setBool(PropNames.Engine.PROP_FLOATING_PUNCTUATION, checked) }
        }
    }
}

@Composable
private fun IndentsTab(props: SRProperties, onCommit: (SRProperties.() -> Unit) -> Unit) {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        DiscreteNumberControl(
            label = stringResource(R.string.left),
            value = props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_LEFT, 10),
            valueDisplay = stringResource(R.string.format_number_px, props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_LEFT, 10)),
            values = ReadingDefaults.MARGINS,
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_PAGE_MARGIN_LEFT, v) } }
        )
        DiscreteNumberControl(
            label = stringResource(R.string.right),
            value = props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_RIGHT, 10),
            valueDisplay = stringResource(R.string.format_number_px, props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_RIGHT, 10)),
            values = ReadingDefaults.MARGINS,
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_PAGE_MARGIN_RIGHT, v) } }
        )
        DiscreteNumberControl(
            label = stringResource(R.string.top),
            value = props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_TOP, 10),
            valueDisplay = stringResource(R.string.format_number_px, props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_TOP, 10)),
            values = ReadingDefaults.MARGINS,
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_PAGE_MARGIN_TOP, v) } }
        )
        DiscreteNumberControl(
            label = stringResource(R.string.bottom),
            value = props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_BOTTOM, 10),
            valueDisplay = stringResource(R.string.format_number_px, props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_BOTTOM, 10)),
            values = ReadingDefaults.MARGINS,
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_PAGE_MARGIN_BOTTOM, v) } }
        )
        DiscreteNumberControl(
            label = stringResource(R.string.line_spacing),
            value = props.getInt(PropNames.Engine.PROP_INTERLINE_SPACE, 100),
            valueDisplay = stringResource(R.string.format_number_percent, props.getInt(PropNames.Engine.PROP_INTERLINE_SPACE, 100)),
            values = LINE_SPACE_VALUES,
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_INTERLINE_SPACE, v) } }
        )
    }
}

@Composable
private fun OtherTab(props: SRProperties, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val fontHintingLabels = stringArrayResource(R.array.font_hinting).toList()
    val shapingLabels = stringArrayResource(R.array.text_shaping).toList()

    val gamma = props.getFloat(PropNames.Engine.PROP_FONT_GAMMA, 1.0f)
    val gammaIdx = nearestIndex(GAMMA_VALUES, gamma)

    val fontHinting = props.getInt(PropNames.Engine.PROP_FONT_HINTING, 0).coerceIn(0, fontHintingLabels.lastIndex)
    val shapingCode = props.getInt(PropNames.Engine.PROP_FONT_SHAPING, 0)
    val shapingIdx = if (shapingCode == 2) 1 else 0

    val minSpace = props.getInt(PropNames.Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT, 75)

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LabeledEnumSelector(
            label = stringResource(R.string.font_gamma),
            selectedIndex = gammaIdx,
            labels = GAMMA_VALUES.map { String.format("%.2f", it) },
            onSelect = { idx ->
                if (idx in GAMMA_VALUES.indices) {
                    onCommit { setFloat(PropNames.Engine.PROP_FONT_GAMMA, GAMMA_VALUES[idx]) }
                }
            }
        )

        LabeledEnumSelector(
            label = stringResource(R.string.font_hinting),
            selectedIndex = fontHinting,
            labels = fontHintingLabels,
            onSelect = { idx -> onCommit { setInt(PropNames.Engine.PROP_FONT_HINTING, idx) } }
        )

        LabeledEnumSelector(
            label = stringResource(R.string.text_shaping),
            selectedIndex = shapingIdx,
            labels = shapingLabels,
            onSelect = { idx -> onCommit { setInt(PropNames.Engine.PROP_FONT_SHAPING, if (idx == 0) 1 else 2) } }
        )

        DiscreteNumberControl(
            label = stringResource(R.string.minimum_space_width),
            value = minSpace,
            valueDisplay = stringResource(R.string.format_number_percent, minSpace),
            values = (25..100).toList(),
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT, v) } }
        )
    }
}

@Composable
private fun HeaderTab(props: SRProperties, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val context = LocalContext.current
    val number = remember { java.text.NumberFormat.getNumberInstance(SettingsManager.activeLang.locale) }
    number.minimumFractionDigits = 0
    number.maximumFractionDigits = 1

    val engineAcc = remember { ReaderEngineObjectsAccessor.leaseEngineObjects() }
    val fontFaces = remember(engineAcc) {
        val faces = engineAcc.crEngineNGBinding?.getFontFaceList() ?: emptyArray()
        ReaderEngineObjectsAccessor.releaseEngineObject(engineAcc)
        faces.toList()
    }

    val fontFace = props.getProperty(PropNames.Engine.PROP_STATUS_FONT_FACE, "")
    val selectedFontIndex = fontFaces.indexOf(fontFace).coerceAtLeast(0)

    val sizePx = props.getInt(PropNames.Engine.PROP_STATUS_FONT_SIZE, -1)
    val sizePt = fontSizePt(sizePx, 10f)
    var sliderPt by remember(sizePt) {
        mutableFloatStateOf(
            sizePt.coerceIn(ReaderStyleLimits.MIN_STATUS_FONT_SIZE_PT, ReaderStyleLimits.MAX_STATUS_FONT_SIZE_PT)
        )
    }

    val statusCode = props.getInt(PropNames.Engine.PROP_STATUS_LINE, 1)
    val statusIdx = when (statusCode) {
        0 -> 0
        1 -> 1
        2 -> 2
        else -> 1
    }

    val locationLabels = stringArrayResource(R.array.header_location).toList()
    val showBattery = props.getBool(PropNames.Engine.PROP_SHOW_BATTERY, true)

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LabeledEnumSelector(
            label = stringResource(R.string.font_face),
            selectedIndex = selectedFontIndex,
            labels = if (fontFaces.isEmpty()) listOf(fontFace) else fontFaces,
            onSelect = { idx ->
                if (idx in fontFaces.indices) {
                    onCommit { setProperty(PropNames.Engine.PROP_STATUS_FONT_FACE, fontFaces[idx]) }
                }
            }
        )

        Text(text = stringResource(R.string.size), style = MaterialTheme.typography.labelLarge)
        Slider(
            value = sliderPt,
            onValueChange = {
                sliderPt = it
                onCommit {
                    setInt(
                        PropNames.Engine.PROP_STATUS_FONT_SIZE,
                        Utils.convertUnits(it, Utils.Units.PT, Utils.Units.PX).roundToInt()
                    )
                }
            },
            valueRange = ReaderStyleLimits.MIN_STATUS_FONT_SIZE_PT..ReaderStyleLimits.MAX_STATUS_FONT_SIZE_PT
        )
        TextStepper(
            valueText = stringResource(R.string.format_font_size_str_pt, number.format(sizePt)),
            onDecrease = {
                var px = props.getInt(PropNames.Engine.PROP_STATUS_FONT_SIZE, -1)
                if (px == -1) {
                    px = Utils.convertUnits(10f, Utils.Units.PT, Utils.Units.PX).toInt()
                }
                if (Utils.convertUnits(px.toFloat(), Utils.Units.PX, Utils.Units.PT) > ReaderStyleLimits.MIN_STATUS_FONT_SIZE_PT) {
                    onCommit { setInt(PropNames.Engine.PROP_STATUS_FONT_SIZE, px - 1) }
                }
            },
            onIncrease = {
                var px = props.getInt(PropNames.Engine.PROP_STATUS_FONT_SIZE, -1)
                if (px == -1) {
                    px = Utils.convertUnits(10f, Utils.Units.PT, Utils.Units.PX).toInt()
                }
                if (Utils.convertUnits(px.toFloat(), Utils.Units.PX, Utils.Units.PT) < ReaderStyleLimits.MAX_STATUS_FONT_SIZE_PT) {
                    onCommit { setInt(PropNames.Engine.PROP_STATUS_FONT_SIZE, px + 1) }
                }
            }
        )

        LabeledEnumSelector(
            label = stringResource(R.string.location),
            selectedIndex = statusIdx,
            labels = locationLabels,
            onSelect = { idx ->
                val code = when (idx) {
                    0 -> 0
                    1 -> 1
                    2 -> 2
                    else -> 1
                }
                onCommit { setInt(PropNames.Engine.PROP_STATUS_LINE, code) }
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChipToggleRow(
                label = stringResource(R.string.status_chapter_marks),
                checked = props.getBool(PropNames.Engine.PROP_STATUS_CHAPTER_MARKS, true)
            ) { checked ->
                onCommit { setBool(PropNames.Engine.PROP_STATUS_CHAPTER_MARKS, checked) }
            }
            ChipToggleRow(
                label = stringResource(R.string.status_time),
                checked = props.getBool(PropNames.Engine.PROP_SHOW_TIME, true)
            ) { checked ->
                onCommit { setBool(PropNames.Engine.PROP_SHOW_TIME, checked) }
            }
            ChipToggleRow(
                label = stringResource(R.string.status_position_percent),
                checked = props.getBool(PropNames.Engine.PROP_SHOW_POS_PERCENT, true)
            ) { checked ->
                onCommit { setBool(PropNames.Engine.PROP_SHOW_POS_PERCENT, checked) }
            }
            ChipToggleRow(
                label = stringResource(R.string.status_position_page),
                checked = props.getBool(PropNames.Engine.PROP_SHOW_PAGE_COUNT, true)
            ) { checked ->
                onCommit {
                    setBool(PropNames.Engine.PROP_SHOW_PAGE_NUMBER, checked)
                    setBool(PropNames.Engine.PROP_SHOW_PAGE_COUNT, checked)
                }
            }
            ChipToggleRow(
                label = stringResource(R.string.status_battery),
                checked = showBattery
            ) { checked ->
                onCommit { setBool(PropNames.Engine.PROP_SHOW_BATTERY, checked) }
            }
            if (showBattery) {
                ChipToggleRow(
                    label = stringResource(R.string.status_battery_percent),
                    checked = props.getBool(PropNames.Engine.PROP_SHOW_BATTERY_PERCENT, true)
                ) { checked ->
                    onCommit { setBool(PropNames.Engine.PROP_SHOW_BATTERY_PERCENT, checked) }
                }
            }
        }
    }
}

@Composable
private fun LanguageTab(
    props: SRProperties,
    bookLanguage: String,
    onCommit: (SRProperties.() -> Unit) -> Unit
) {
    val context = LocalContext.current
    val legacyRendering = isLegacyRendering(props)
    val humanBookLanguage = remember(bookLanguage) {
        CREngineNGBinding.getHumanReadableLocaleName(bookLanguage)
    }

    val supportMulti = props.getBool(PropNames.Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED, true)
    val autosetFallback = props.getBool(PropNames.App.TEXTLANG_FALLBACK_MAIN_LANG_AUTOSET, true)
    val fallbackTag = props.getProperty(PropNames.Engine.PROP_TEXTLANG_MAIN_LANG, "")

    // save this into a val: tringResource(R.string.as_book_s_language)
    val asBookLang = stringResource(R.string.as_book_s_language)

    val langItems = remember {
        val list = ArrayList<Pair<String, String>>()
        list.add("" to asBookLang)
        LanguagesRegistry.languages().forEach { list.add(it.langTag to it.name) }
        list
    }
    val fallbackIndex = if (autosetFallback) {
        0
    } else {
        val idx = langItems.indexOfFirst { it.first == fallbackTag }
        if (idx >= 0) idx else 0
    }

    val dicts = remember {
        LanguagesRegistry.dictionaries().filterNot { it.isHidden }
    }
    val dictLabels = dicts.map { it.name }
    val currentDictCode = props.getProperty(PropNames.Engine.PROP_HYPHENATION_DICT, "")
    val dictIndex = dicts.indexOfFirst { it.code == currentDictCode }.let { if (it >= 0) it else 0 }

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = stringResource(R.string.document_language_) + " " + humanBookLanguage,
            style = MaterialTheme.typography.bodyMedium
        )

        LabeledSwitch(
            label = stringResource(R.string.support_for_multilingual_documents),
            checked = supportMulti,
            enabled = !legacyRendering
        ) { checked ->
            onCommit { setBool(PropNames.Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED, checked) }
        }

        if (legacyRendering) {
            Text(
                text = stringResource(R.string._not_available_because_legacy_rendering_is_enabled_),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (supportMulti && !legacyRendering) {
            LabeledEnumSelector(
                label = stringResource(R.string.fallback_language_),
                selectedIndex = fallbackIndex,
                labels = langItems.map { it.second },
                onSelect = { idx ->
                    val selectedTag = langItems.getOrNull(idx)?.first ?: ""
                    if (idx == 0 || selectedTag.isEmpty()) {
                        onCommit { setBool(PropNames.App.TEXTLANG_FALLBACK_MAIN_LANG_AUTOSET, true) }
                    } else {
                        onCommit {
                            setBool(PropNames.App.TEXTLANG_FALLBACK_MAIN_LANG_AUTOSET, false)
                            setProperty(PropNames.Engine.PROP_TEXTLANG_MAIN_LANG, selectedTag)
                        }
                    }
                }
            )
            LabeledSwitch(
                label = stringResource(R.string.allow_hyphenations),
                checked = props.getBool(PropNames.Engine.PROP_TEXTLANG_HYPHENATION_ENABLED, true)
            ) { checked ->
                onCommit { setBool(PropNames.Engine.PROP_TEXTLANG_HYPHENATION_ENABLED, checked) }
            }
        } else {
            LabeledEnumSelector(
                label = stringResource(R.string.hyphenation_dictionary_),
                selectedIndex = dictIndex,
                labels = if (dictLabels.isEmpty()) listOf("") else dictLabels,
                onSelect = { idx ->
                    val selected = dicts.getOrNull(idx)
                    if (selected != null) {
                        onCommit { setProperty(PropNames.Engine.PROP_HYPHENATION_DICT, selected.code) }
                    }
                }
            )
        }

        LabeledSwitch(
            label = stringResource(R.string.show_footnotes_at_bottom_of_page),
            checked = props.getBool(PropNames.Engine.PROP_FOOTNOTES, true)
        ) { checked ->
            onCommit { setBool(PropNames.Engine.PROP_FOOTNOTES, checked) }
        }
    }
}

@Composable
private fun DocumentTab(props: SRProperties, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val embeddedStylesDef = props.getInt(PropNames.App.PROP_DOC_EMBEDDED_STYLES_DEF, -1)
    val embeddedStyles = props.getBool(PropNames.Document.PROP_PER_DOC_EMBEDDED_STYLES, true)
    val useByDefault = embeddedStylesDef >= 0
    val embeddedFonts = props.getBool(PropNames.Document.PROP_PER_DOC_EMBEDDED_FONTS, true)
    val legacyRendering = isLegacyRendering(props)

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = stringResource(R.string.following_options_apply_only_to_current_document_),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        LabeledSwitch(
            label = stringResource(R.string.allow_embedded_document_styles),
            checked = embeddedStyles
        ) { checked ->
            onCommit {
                setBool(PropNames.Document.PROP_PER_DOC_EMBEDDED_STYLES, checked)
                if (useByDefault) {
                    setInt(PropNames.App.PROP_DOC_EMBEDDED_STYLES_DEF, if (checked) 1 else 0)
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = useByDefault,
                onCheckedChange = { checked ->
                    onCommit {
                        if (checked) {
                            setInt(PropNames.App.PROP_DOC_EMBEDDED_STYLES_DEF, if (embeddedStyles) 1 else 0)
                        } else {
                            setInt(PropNames.App.PROP_DOC_EMBEDDED_STYLES_DEF, -1)
                        }
                    }
                }
            )
            Text(
                text = stringResource(R.string.use_by_default_for_new_files),
                style = MaterialTheme.typography.bodyMedium
            )
        }

        HorizontalDivider()

        LabeledSwitch(
            label = stringResource(R.string.allow_embedded_document_fonts),
            checked = embeddedFonts,
            enabled = embeddedStyles
        ) { checked ->
            onCommit { setBool(PropNames.Document.PROP_PER_DOC_EMBEDDED_FONTS, checked) }
        }

        LabeledSwitch(
            label = stringResource(R.string.legacy_rendering),
            checked = legacyRendering
        ) { checked ->
            onCommit {
                if (checked) {
                    setInt(
                        PropNames.Document.PROP_PER_DOC_REQUESTED_DOM_VERSION,
                        CREngineNGBinding.DOM_VERSION_LEGACY
                    )
                    setInt(
                        PropNames.Document.PROP_PER_DOC_RENDER_BLOCK_RENDERING_FLAGS,
                        CREngineNGBinding.BLOCK_RENDERING_FLAGS_LEGACY
                    )
                } else {
                    setInt(
                        PropNames.Document.PROP_PER_DOC_REQUESTED_DOM_VERSION,
                        CREngineNGBinding.DOM_VERSION_CURRENT
                    )
                    setInt(
                        PropNames.Document.PROP_PER_DOC_RENDER_BLOCK_RENDERING_FLAGS,
                        CREngineNGBinding.BLOCK_RENDERING_FLAGS_WEB
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string._disables_support_for_multilingual_documents_the_float_property_ruby_and_mathml_elements_),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LabeledSwitch(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun TextStepper(
    valueText: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = valueText,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
                    .clickable(onClick = onDecrease),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "-", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium))
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
                    .clickable(onClick = onIncrease),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "+", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium))
            }
        }
    }
}

@Composable
private fun LabeledPalette(
    label: String,
    selectedColor: Int,
    onSelect: (Int) -> Unit
) {
    var showColorPicker by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { showColorPicker = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = stringResource(R.string.custom_color),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            PALETTE_COLORS.forEach { color ->
                val selected = (selectedColor and 0x00FFFFFF) == (color and 0x00FFFFFF)
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(ComposeColor(color), CircleShape)
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = CircleShape
                        )
                        .clickable { onSelect(color) }
                )
            }
        }
    }

    if (showColorPicker) {
        CustomColorPickerDialog(
            initialColor = selectedColor,
            onDismiss = { showColorPicker = false },
            onColorSelected = {
                onSelect(it)
                showColorPicker = false
            }
        )
    }
}

@Composable
private fun CustomColorPickerDialog(
    initialColor: Int,
    onDismiss: () -> Unit,
    onColorSelected: (Int) -> Unit
) {
    var r by remember { mutableIntStateOf((initialColor shr 16) and 0xFF) }
    var g by remember { mutableIntStateOf((initialColor shr 8) and 0xFF) }
    var b by remember { mutableIntStateOf(initialColor and 0xFF) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.text_color),
                    style = MaterialTheme.typography.titleLarge
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp)
                        .background(ComposeColor(red = r, green = g, blue = b), RoundedCornerShape(8.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                )

                ColorSlider(label = "R", value = r, onValueChange = { r = it })
                ColorSlider(label = "G", value = g, onValueChange = { g = it })
                ColorSlider(label = "B", value = b, onValueChange = { b = it })

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(android.R.string.cancel),
                        modifier = Modifier
                            .clickable(onClick = onDismiss)
                            .padding(12.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(android.R.string.ok),
                        modifier = Modifier
                            .clickable { onColorSelected(android.graphics.Color.rgb(r, g, b)) }
                            .padding(12.dp),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorSlider(label: String, value: Int, onValueChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = label, modifier = Modifier.width(16.dp), style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            valueRange = 0f..255f,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value.toString(),
            modifier = Modifier.width(32.dp),
            style = MaterialTheme.typography.bodySmall,
            textAlign = androidx.compose.ui.text.style.TextAlign.End
        )
    }
}

@Composable
private fun ChipToggleRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    FilterChip(selected = checked, onClick = { onToggle(!checked) }, label = { Text(label) })
}

@Composable
private fun LabeledEnumSelector(
    label: String,
    selectedIndex: Int,
    labels: List<String>,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = labels.getOrNull(selectedIndex) ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1
                )
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                labels.forEachIndexed { idx, text ->
                    DropdownMenuItem(
                        text = { Text(text) },
                        onClick = {
                            onSelect(idx)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscreteNumberControl(
    label: String,
    value: Int,
    valueDisplay: String,
    values: List<Int>,
    onSet: (Int) -> Unit
) {
    val nearest = nearestValue(values, value)
    var sliderValue by remember(nearest) { mutableFloatStateOf(nearest.toFloat()) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
        Slider(
            value = sliderValue,
            onValueChange = {
                sliderValue = it
                onSet(nearestValue(values, it.roundToInt()))
            },
            valueRange = values.first().toFloat()..values.last().toFloat()
        )
        TextStepper(
            valueText = valueDisplay,
            onDecrease = {
                val idx = values.indexOf(nearest).coerceAtLeast(0)
                if (idx > 0) {
                    onSet(values[idx - 1])
                }
            },
            onIncrease = {
                val idx = values.indexOf(nearest).coerceAtLeast(0)
                if (idx < values.lastIndex) {
                    onSet(values[idx + 1])
                }
            }
        )
    }
}

private fun isLegacyRendering(props: SRProperties): Boolean {
    val flags = props.getInt(
        PropNames.Document.PROP_PER_DOC_RENDER_BLOCK_RENDERING_FLAGS,
        CREngineNGBinding.BLOCK_RENDERING_FLAGS_WEB
    )
    val dom = props.getInt(
        PropNames.Document.PROP_PER_DOC_REQUESTED_DOM_VERSION,
        CREngineNGBinding.DOM_VERSION_CURRENT
    )
    return flags == 0 || dom < 20180524
}

private fun nearestIndex(array: FloatArray, value: Float): Int {
    var min = abs(array[0] - value)
    var idx = 0
    for (i in 1 until array.size) {
        val diff = abs(array[i] - value)
        if (diff < min) {
            min = diff
            idx = i
        }
    }
    return idx
}

private fun nearestValue(values: List<Int>, value: Int): Int {
    var best = values.first()
    var min = abs(best - value)
    for (v in values) {
        val diff = abs(v - value)
        if (diff < min) {
            min = diff
            best = v
        }
    }
    return best
}

private fun fontSizePt(px: Int, defaultPt: Float): Float =
    if (px > 0) Utils.convertUnits(px.toFloat(), Utils.Units.PX, Utils.Units.PT) else defaultPt

private fun weightName(weight: Int, context: android.content.Context): String {
    return when (weight) {
        100 -> context.getString(R.string.font_weight_thin)
        200 -> context.getString(R.string.font_weight_extralight)
        300 -> context.getString(R.string.font_weight_light)
        350 -> context.getString(R.string.font_weight_book)
        400 -> context.getString(R.string.font_weight_regular)
        500 -> context.getString(R.string.font_weight_medium)
        600 -> context.getString(R.string.font_weight_semibold)
        700 -> context.getString(R.string.font_weight_bold)
        800 -> context.getString(R.string.font_weight_extrabold)
        900 -> context.getString(R.string.font_weight_black)
        950 -> context.getString(R.string.font_weight_extrablack)
        else -> weight.toString()
    }
}

private val PALETTE_COLORS = listOf(
    "#000000".toColorInt(),
    "#424242".toColorInt(),
    "#797979".toColorInt(),
    "#A9A9A9".toColorInt(),
    "#D6D6D6".toColorInt(),
    "#FFFFFF".toColorInt(),
    "#941100".toColorInt(),
    "#945200".toColorInt(),
    "#929000".toColorInt(),
    "#008F00".toColorInt(),
    "#009193".toColorInt(),
    "#005493".toColorInt(),
    "#011993".toColorInt(),
    "#531B93".toColorInt(),
    "#942193".toColorInt(),
    "#941751".toColorInt(),
    "#FF2600".toColorInt(),
    "#FF9300".toColorInt(),
    "#FFFB00".toColorInt(),
    "#8EFA00".toColorInt(),
    "#00F900".toColorInt(),
    "#0096FF".toColorInt(),
    "#0433FF".toColorInt(),
    "#9433FF".toColorInt(),
    "#FF40FF".toColorInt(),
    "#FF2F92".toColorInt(),
    "#FFD479".toColorInt(),
    "#FFFC79".toColorInt(),
    "#D4FB79".toColorInt(),
    "#73FCD6".toColorInt(),
    "#76D6FF".toColorInt(),
    "#7A81FF".toColorInt(),
    "#D783FF".toColorInt(),
    "#FF85FF".toColorInt(),
    "#FF8AD8".toColorInt(),
    "#B8BBA7".toColorInt(),
    "#003F53".toColorInt()
)

private val GAMMA_VALUES = floatArrayOf(
    0.30f, 0.35f, 0.40f, 0.45f, 0.50f, 0.55f, 0.60f, 0.65f,
    0.70f, 0.75f, 0.80f, 0.85f, 0.90f, 0.95f, 0.98f, 1.00f,
    1.02f, 1.05f, 1.10f, 1.15f, 1.20f, 1.25f, 1.30f, 1.35f,
    1.40f, 1.45f, 1.50f, 1.60f, 1.70f, 1.80f, 1.90f, 2.00f,
    2.10f, 2.20f, 2.30f, 2.40f, 2.50f, 2.60f, 2.70f, 2.80f,
    2.90f, 3.00f, 3.10f, 3.20f, 3.40f, 3.60f, 3.80f, 4.00f
)

private val LINE_SPACE_VALUES = listOf(
    80, 81, 82, 83, 84, 85, 86, 87, 88, 89,
    90, 91, 92, 93, 94, 95, 96, 97, 98, 99,
    100, 101, 102, 103, 104, 105, 106, 107, 108, 109,
    110, 111, 112, 113, 114, 115, 116, 117, 118, 119,
    120, 125, 130, 135, 140, 145, 150, 155, 160, 165,
    170, 175, 180, 185, 190, 195, 200
)