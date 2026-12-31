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

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.key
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
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.ui.icons.Icons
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.eu.nl.syu.yareader.engine.EngineRenderingMode
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.dictionary.LanguagesRegistry
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.ReadingDefaults
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.eu.nl.syu.yareader.reader.ReaderStyleLimits
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.ui.SettingChoices
import org.eu.nl.syu.yareader.ui.platform.PageScrollbar
import org.eu.nl.syu.yareader.ui.platform.hasMouse
import org.eu.nl.syu.yareader.ui.platform.wheelToTheSide
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.toArgb

@Composable
fun ReaderStyleSheet(
    initialProps: SRProperties,
    bookLanguage: String,
    onApplyProps: (SRProperties) -> Unit,
    onBack: () -> Unit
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
        ReaderTextBasics(props = props, fontFaces = fontFaces, onCommit = ::commit, onShowAll = { showAll = true }, onBack = onBack)
        return
    }

    val tabs = listOf(
        Res.string.reader_tab_colors, Res.string.reader_margins,
        Res.string.reader_tab_header, Res.string.language, Res.string.reader_tab_document
    )
    val tabScroll = rememberScrollState()
    // Not so high that the page can't be seen. In a window there is also something of it at the sides
    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(if (hasMouse) .66f else .5f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { showAll = false }, modifier = Modifier.padding(start = 8.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
            }
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTab,
                modifier = Modifier.weight(1f).wheelToTheSide(tabScroll),
                scrollState = tabScroll,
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
        Box(modifier = Modifier.weight(1f)) {
            // Each tab begins at its top
            val scroll = key(selectedTab) { rememberScrollState() }
            Box(modifier = Modifier.padding(start = 24.dp, top = 12.dp, end = 24.dp)) {
                when (selectedTab) {
                    0 -> CommonTab(props = props, scroll = scroll, onCommit = ::commit)
                    1 -> IndentsTab(props = props, scroll = scroll, onCommit = ::commit)
                    2 -> ReaderStatusBarTab(props = props, scroll = scroll, fontFaces = fontFaces, onCommit = ::commit)
                    3 -> LanguageTab(props = props, scroll = scroll, bookLanguage = bookLanguage, onCommit = ::commit)
                    4 -> DocumentTab(props = props, scroll = scroll, onCommit = ::commit)
                }
            }
            PageScrollbar(scroll)
        }
    }
}

@Composable
private fun rememberFontFaces(): List<String> = remember {
    val engine = ReaderEngineObjectsAccessor.leaseEngineObjects()
    try {
        engine.engine?.getFontFaceList()?.toList().orEmpty()
    } finally {
        ReaderEngineObjectsAccessor.releaseEngineObject(engine)
    }
}

@Composable
private fun CommonTab(props: SRProperties, scroll: ScrollState, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val number = remember { java.text.NumberFormat.getNumberInstance(SettingsManager.activeLang.locale) }
    number.minimumFractionDigits = 0
    number.maximumFractionDigits = 1

    val fontFace = props.getProperty(PropNames.Engine.PROP_FONT_FACE, "")
    val fontSizePx = props.getInt(PropNames.Engine.PROP_FONT_SIZE, -1)
    val fontSizePt = fontSizePt(fontSizePx, 12f)
    val weight = props.getInt(PropNames.Engine.PROP_FONT_BASE_WEIGHT, 400)
    val weightSuffix = if (weight == 400) "" else ", ${weightName(weight)}"
    val desc = stringResource(Res.string.format_font_spec, fontFace, number.format(fontSizePt)) + weightSuffix

    val currentTextColor = props.getColor(PropNames.Engine.PROP_FONT_COLOR, 0)
    val currentBackgroundColor = props.getColor(PropNames.Engine.PROP_BACKGROUND_COLOR, 0xFFFFFF)
    val backgroundId = props.getProperty(PropNames.App.BACKGROUND_IMAGE, SettingsManager.BACKGROUND_NONE.id)
    val useImageBackground = backgroundId != SettingsManager.BACKGROUND_NONE.id

    val backgrounds = remember { AppServices.current.pageBackgrounds.all() }

    Column(
        modifier = Modifier.verticalScroll(scroll)
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(text = desc, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = stringResource(Res.string.size), modifier = Modifier.width(96.dp))
            TextStepper(
                valueText = stringResource(Res.string.format_font_size_str_pt, number.format(fontSizePt)),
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
            label = stringResource(Res.string.text_color),
            selectedColor = currentTextColor
        ) { color ->
            onCommit {
                setColor(PropNames.Engine.PROP_FONT_COLOR, color)
                setColor(PropNames.Engine.PROP_STATUS_FONT_COLOR, color)
            }
        }

        HorizontalDivider()

        Text(text = stringResource(Res.string.background_style), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !useImageBackground,
                onClick = {
                    onCommit { setProperty(PropNames.App.BACKGROUND_IMAGE, SettingsManager.BACKGROUND_NONE.id) }
                },
                label = { Text(stringResource(Res.string.solid_color)) }
            )
            FilterChip(
                selected = useImageBackground,
                onClick = {
                    val fallback = backgrounds.firstOrNull()?.id ?: SettingsManager.BACKGROUND_NONE.id
                    onCommit { setProperty(PropNames.App.BACKGROUND_IMAGE, fallback) }
                },
                label = { Text(stringResource(Res.string.image)) }
            )
        }

        if (useImageBackground) {
            val selectedIdx = backgrounds.indexOfFirst { it.id == backgroundId }.coerceAtLeast(0)
            val labels = backgrounds.map {
                it.name ?: pageBackgroundLabel(it.id)?.let { label -> stringResource(label) } ?: it.id
            }
            LabeledEnumSelector(
                label = stringResource(Res.string.background_image),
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
                label = stringResource(Res.string.solid_color),
                selectedColor = currentBackgroundColor
            ) { color ->
                onCommit { setColor(PropNames.Engine.PROP_BACKGROUND_COLOR, color) }
            }
        }
    }
}

@Composable
private fun FontTab(props: SRProperties, scroll: ScrollState, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val number = remember { java.text.NumberFormat.getNumberInstance(SettingsManager.activeLang.locale) }
    number.minimumFractionDigits = 0
    number.maximumFractionDigits = 1

    val engineAcc = remember { ReaderEngineObjectsAccessor.leaseEngineObjects() }
    val fontFaces = remember(engineAcc) {
        val faces = engineAcc.engine?.getFontFaceList() ?: emptyArray()
        ReaderEngineObjectsAccessor.releaseEngineObject(engineAcc)
        faces.toList()
    }

    val fontFace = props.getProperty(PropNames.Engine.PROP_FONT_FACE, "")
    val fontSizePx = props.getInt(PropNames.Engine.PROP_FONT_SIZE, -1)
    val fontSizePt = fontSizePt(fontSizePx, 12f)
    val selectedFontIndex = fontFaces.indexOf(fontFace).coerceAtLeast(0)

    val fontWeight = props.getInt(PropNames.Engine.PROP_FONT_BASE_WEIGHT, 400)
    val nativeWeights = remember(fontFace) { ReaderEngines.active.getAvailableFontWeight(fontFace).toList() }
    val synthWeights = remember { ReaderEngines.active.getAvailableSynthFontWeight().toList() }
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
        val named = weightName(weight)
        if (!nativeWeights.contains(weight)) {
            "$weight ($named, ${stringResource(Res.string.font_weight_fake)})"
        } else {
            "$weight ($named)"
        }
    }
    val selectedWeightIndex = mergedWeights.indexOf(fontWeight).let { if (it >= 0) it else 0 }

    Column(
        modifier = Modifier.verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LabeledEnumSelector(
            label = stringResource(Res.string.font_face),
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
        Text(text = stringResource(Res.string.size), style = MaterialTheme.typography.labelLarge)
        Slider(
            value = sliderFontPt,
            onValueChange = { sliderFontPt = it },
            // The book is set again for every change, so only when the finger is lifted
            onValueChangeFinished = {
                onCommit {
                    setInt(
                        PropNames.Engine.PROP_FONT_SIZE,
                        Utils.convertUnits(sliderFontPt, Utils.Units.PT, Utils.Units.PX).roundToInt()
                    )
                }
            },
            valueRange = ReaderStyleLimits.MIN_FONT_SIZE_PT..ReaderStyleLimits.MAX_FONT_SIZE_PT
        )
        TextStepper(
            valueText = stringResource(Res.string.format_font_size_str_pt, number.format(fontSizePt)),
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
            label = stringResource(Res.string.default_font_weight),
            selectedIndex = selectedWeightIndex,
            labels = weightLabels,
            onSelect = { idx ->
                if (idx in mergedWeights.indices) {
                    onCommit { setInt(PropNames.Engine.PROP_FONT_BASE_WEIGHT, mergedWeights[idx]) }
                }
            }
        )

        LabeledSwitch(
            label = stringResource(Res.string.kerning),
            checked = props.getBool(PropNames.Engine.PROP_FONT_KERNING_ENABLED, true)
        ) { checked ->
            onCommit { setBool(PropNames.Engine.PROP_FONT_KERNING_ENABLED, checked) }
        }

        LabeledSwitch(
            label = stringResource(Res.string.hanging_punctuation),
            checked = props.getBool(PropNames.Engine.PROP_FLOATING_PUNCTUATION, true)
        ) { checked ->
            onCommit { setBool(PropNames.Engine.PROP_FLOATING_PUNCTUATION, checked) }
        }

        LabeledSwitch(
            label = stringResource(Res.string.avoid_single_lines),
            checked = props.getBool(PropNames.Engine.PROP_AVOID_SINGLE_LINES, true)
        ) { checked ->
            onCommit { setBool(PropNames.Engine.PROP_AVOID_SINGLE_LINES, checked) }
        }
    }
}

@Composable
private fun IndentsTab(props: SRProperties, scroll: ScrollState, onCommit: (SRProperties.() -> Unit) -> Unit) {
    Column(
        modifier = Modifier.verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        DiscreteNumberControl(
            label = stringResource(Res.string.left),
            value = props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_LEFT, 10),
            valueDisplay = stringResource(Res.string.format_number_px, props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_LEFT, 10)),
            values = ReadingDefaults.MARGINS,
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_PAGE_MARGIN_LEFT, v) } }
        )
        DiscreteNumberControl(
            label = stringResource(Res.string.right),
            value = props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_RIGHT, 10),
            valueDisplay = stringResource(Res.string.format_number_px, props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_RIGHT, 10)),
            values = ReadingDefaults.MARGINS,
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_PAGE_MARGIN_RIGHT, v) } }
        )
        DiscreteNumberControl(
            label = stringResource(Res.string.top),
            value = props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_TOP, 10),
            valueDisplay = stringResource(Res.string.format_number_px, props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_TOP, 10)),
            values = ReadingDefaults.MARGINS,
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_PAGE_MARGIN_TOP, v) } }
        )
        DiscreteNumberControl(
            label = stringResource(Res.string.bottom),
            value = props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_BOTTOM, 10),
            valueDisplay = stringResource(Res.string.format_number_px, props.getInt(PropNames.Engine.PROP_PAGE_MARGIN_BOTTOM, 10)),
            values = ReadingDefaults.MARGINS,
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_PAGE_MARGIN_BOTTOM, v) } }
        )
        DiscreteNumberControl(
            label = stringResource(Res.string.line_spacing),
            value = props.getInt(PropNames.Engine.PROP_INTERLINE_SPACE, 100),
            valueDisplay = stringResource(Res.string.format_number_percent, props.getInt(PropNames.Engine.PROP_INTERLINE_SPACE, 100)),
            values = LINE_SPACE_VALUES,
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_INTERLINE_SPACE, v) } }
        )
        val paragraphSpace = props.getInt(PropNames.Engine.PROP_PARAGRAPH_SPACE, 0)
        DiscreteNumberControl(
            label = stringResource(Res.string.paragraph_spacing),
            value = paragraphSpace,
            valueDisplay = if (paragraphSpace == 0) stringResource(Res.string.paragraph_spacing_of_book)
            else stringResource(Res.string.paragraph_spacing_least, paragraphSpace),
            values = PARAGRAPH_SPACE_VALUES,
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_PARAGRAPH_SPACE, v) } }
        )
    }
}

@Composable
private fun OtherTab(props: SRProperties, scroll: ScrollState, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val fontHintingLabels = SettingChoices.fontHinting.map { stringResource(it.second) }
    val shapingLabels = SettingChoices.textShaping.map { stringResource(it.second) }

    val gamma = props.getFloat(PropNames.Engine.PROP_FONT_GAMMA, 1.0f)
    val gammaIdx = nearestIndex(GAMMA_VALUES, gamma)

    val fontHinting = props.getInt(PropNames.Engine.PROP_FONT_HINTING, 0).coerceIn(0, fontHintingLabels.lastIndex)
    val shapingCode = props.getInt(PropNames.Engine.PROP_FONT_SHAPING, 0)
    val shapingIdx = if (shapingCode == 2) 1 else 0

    val minSpace = props.getInt(PropNames.Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT, 75)
    val maxLetterSpacing = props.getInt(PropNames.Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT, 3)

    Column(
        modifier = Modifier.verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LabeledEnumSelector(
            label = stringResource(Res.string.font_gamma),
            selectedIndex = gammaIdx,
            labels = GAMMA_VALUES.map { String.format("%.2f", it) },
            onSelect = { idx ->
                if (idx in GAMMA_VALUES.indices) {
                    onCommit { setFloat(PropNames.Engine.PROP_FONT_GAMMA, GAMMA_VALUES[idx]) }
                }
            }
        )

        LabeledEnumSelector(
            label = stringResource(Res.string.font_hinting),
            selectedIndex = fontHinting,
            labels = fontHintingLabels,
            onSelect = { idx -> onCommit { setInt(PropNames.Engine.PROP_FONT_HINTING, idx) } }
        )

        LabeledEnumSelector(
            label = stringResource(Res.string.text_shaping),
            selectedIndex = shapingIdx,
            labels = shapingLabels,
            onSelect = { idx -> onCommit { setInt(PropNames.Engine.PROP_FONT_SHAPING, if (idx == 0) 1 else 2) } }
        )

        DiscreteNumberControl(
            label = stringResource(Res.string.minimum_space_width),
            value = minSpace,
            valueDisplay = stringResource(Res.string.format_number_percent, minSpace),
            values = (25..100).toList(),
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT, v) } }
        )

        DiscreteNumberControl(
            label = stringResource(Res.string.max_letter_spacing),
            value = maxLetterSpacing,
            valueDisplay = stringResource(Res.string.format_number_percent, maxLetterSpacing),
            values = (0..10).toList(),
            onSet = { v -> onCommit { setInt(PropNames.Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT, v) } }
        )
    }
}

@Composable
private fun LanguageTab(
    props: SRProperties,
    scroll: ScrollState,
    bookLanguage: String,
    onCommit: (SRProperties.() -> Unit) -> Unit
) {
    val legacyRendering = isLegacyRendering(props)
    val humanBookLanguage = remember(bookLanguage) {
        ReaderEngines.active.getHumanReadableLocaleName(bookLanguage)
    }

    val supportMulti = props.getBool(PropNames.Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED, true)
    val autosetFallback = props.getBool(PropNames.App.TEXTLANG_FALLBACK_MAIN_LANG_AUTOSET, true)
    val fallbackTag = props.getProperty(PropNames.Engine.PROP_TEXTLANG_MAIN_LANG, "")

    // save this into a val: tringResource(Res.string.as_book_s_language)
    val asBookLang = stringResource(Res.string.as_book_s_language)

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
        modifier = Modifier.verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = stringResource(Res.string.document_language_) + " " + humanBookLanguage,
            style = MaterialTheme.typography.bodyMedium
        )

        LabeledSwitch(
            label = stringResource(Res.string.support_for_multilingual_documents),
            checked = supportMulti,
            enabled = !legacyRendering
        ) { checked ->
            onCommit { setBool(PropNames.Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED, checked) }
        }

        if (legacyRendering) {
            Text(
                text = stringResource(Res.string._not_available_because_legacy_rendering_is_enabled_),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (supportMulti && !legacyRendering) {
            LabeledEnumSelector(
                label = stringResource(Res.string.fallback_language_),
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
                label = stringResource(Res.string.allow_hyphenations),
                checked = props.getBool(PropNames.Engine.PROP_TEXTLANG_HYPHENATION_ENABLED, true)
            ) { checked ->
                onCommit { setBool(PropNames.Engine.PROP_TEXTLANG_HYPHENATION_ENABLED, checked) }
            }
        } else {
            LabeledEnumSelector(
                label = stringResource(Res.string.hyphenation_dictionary_),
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
            label = stringResource(Res.string.show_footnotes_at_bottom_of_page),
            checked = props.getBool(PropNames.Engine.PROP_FOOTNOTES, true)
        ) { checked ->
            onCommit { setBool(PropNames.Engine.PROP_FOOTNOTES, checked) }
        }
    }
}

@Composable
private fun DocumentTab(props: SRProperties, scroll: ScrollState, onCommit: (SRProperties.() -> Unit) -> Unit) {
    val embeddedStylesDef = props.getInt(PropNames.App.PROP_DOC_EMBEDDED_STYLES_DEF, -1)
    val embeddedStyles = props.getBool(PropNames.Document.PROP_PER_DOC_EMBEDDED_STYLES, true)
    val useByDefault = embeddedStylesDef >= 0
    val embeddedFonts = props.getBool(PropNames.Document.PROP_PER_DOC_EMBEDDED_FONTS, true)
    val legacyMode = ReaderEngines.active.legacyRenderingMode

    Column(
        modifier = Modifier.verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = stringResource(Res.string.following_options_apply_only_to_current_document_),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        LabeledSwitch(
            label = stringResource(Res.string.allow_embedded_document_styles),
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
                text = stringResource(Res.string.use_by_default_for_new_files),
                style = MaterialTheme.typography.bodyMedium
            )
        }

        HorizontalDivider()

        LabeledSwitch(
            label = stringResource(Res.string.allow_embedded_document_fonts),
            checked = embeddedFonts,
            enabled = embeddedStyles
        ) { checked ->
            onCommit { setBool(PropNames.Document.PROP_PER_DOC_EMBEDDED_FONTS, checked) }
        }

        if (legacyMode != null) {
            LabeledSwitch(
                label = stringResource(Res.string.legacy_rendering),
                checked = isLegacyRendering(props)
            ) { checked ->
                val mode = if (checked) legacyMode else ReaderEngines.active.defaultRenderingMode
                onCommit {
                    setInt(PropNames.Document.PROP_PER_DOC_REQUESTED_DOM_VERSION, mode.domVersion)
                    setInt(PropNames.Document.PROP_PER_DOC_RENDER_BLOCK_RENDERING_FLAGS, mode.blockRenderingFlags)
                }
            }

            Text(
                text = stringResource(Res.string._disables_support_for_multilingual_documents_the_float_property_ruby_and_mathml_elements_),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun LabeledSwitch(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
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
    val scroll = rememberScrollState()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .wheelToTheSide(scroll)
                .horizontalScroll(scroll),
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
                    Icons.Filled.Add,
                    contentDescription = stringResource(Res.string.custom_color),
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
                    text = stringResource(Res.string.text_color),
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
                        text = stringResource(Res.string.cancel),
                        modifier = Modifier
                            .clickable(onClick = onDismiss)
                            .padding(12.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(Res.string.ok),
                        modifier = Modifier
                            .clickable { onColorSelected(ComposeColor(r, g, b).toArgb()) }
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
internal fun LabeledEnumSelector(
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
            onValueChange = { sliderValue = it },
            // The book is set again for every change, so only when the finger is lifted
            onValueChangeFinished = { onSet(nearestValue(values, sliderValue.roundToInt())) },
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
    val provider = ReaderEngines.active
    val defaultMode = provider.defaultRenderingMode
    val flags = props.getInt(
        PropNames.Document.PROP_PER_DOC_RENDER_BLOCK_RENDERING_FLAGS,
        defaultMode.blockRenderingFlags
    )
    val dom = props.getInt(
        PropNames.Document.PROP_PER_DOC_REQUESTED_DOM_VERSION,
        defaultMode.domVersion
    )
    return provider.isLegacyRenderingMode(EngineRenderingMode(dom, flags))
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

private fun weightName(weight: Int): String {
    return when (weight) {
        100 -> textOf(Res.string.font_weight_thin)
        200 -> textOf(Res.string.font_weight_extralight)
        300 -> textOf(Res.string.font_weight_light)
        350 -> textOf(Res.string.font_weight_book)
        400 -> textOf(Res.string.font_weight_regular)
        500 -> textOf(Res.string.font_weight_medium)
        600 -> textOf(Res.string.font_weight_semibold)
        700 -> textOf(Res.string.font_weight_bold)
        800 -> textOf(Res.string.font_weight_extrabold)
        900 -> textOf(Res.string.font_weight_black)
        950 -> textOf(Res.string.font_weight_extrablack)
        else -> weight.toString()
    }
}

private val PALETTE_COLORS = listOf(
    0xFF000000.toInt(),
    0xFF424242.toInt(),
    0xFF797979.toInt(),
    0xFFA9A9A9.toInt(),
    0xFFD6D6D6.toInt(),
    0xFFFFFFFF.toInt(),
    0xFF941100.toInt(),
    0xFF945200.toInt(),
    0xFF929000.toInt(),
    0xFF008F00.toInt(),
    0xFF009193.toInt(),
    0xFF005493.toInt(),
    0xFF011993.toInt(),
    0xFF531B93.toInt(),
    0xFF942193.toInt(),
    0xFF941751.toInt(),
    0xFFFF2600.toInt(),
    0xFFFF9300.toInt(),
    0xFFFFFB00.toInt(),
    0xFF8EFA00.toInt(),
    0xFF00F900.toInt(),
    0xFF0096FF.toInt(),
    0xFF0433FF.toInt(),
    0xFF9433FF.toInt(),
    0xFFFF40FF.toInt(),
    0xFFFF2F92.toInt(),
    0xFFFFD479.toInt(),
    0xFFFFFC79.toInt(),
    0xFFD4FB79.toInt(),
    0xFF73FCD6.toInt(),
    0xFF76D6FF.toInt(),
    0xFF7A81FF.toInt(),
    0xFFD783FF.toInt(),
    0xFFFF85FF.toInt(),
    0xFFFF8AD8.toInt(),
    0xFFB8BBA7.toInt(),
    0xFF003F53.toInt()
)

private val GAMMA_VALUES = floatArrayOf(
    0.30f, 0.35f, 0.40f, 0.45f, 0.50f, 0.55f, 0.60f, 0.65f,
    0.70f, 0.75f, 0.80f, 0.85f, 0.90f, 0.95f, 0.98f, 1.00f,
    1.02f, 1.05f, 1.10f, 1.15f, 1.20f, 1.25f, 1.30f, 1.35f,
    1.40f, 1.45f, 1.50f, 1.60f, 1.70f, 1.80f, 1.90f, 2.00f,
    2.10f, 2.20f, 2.30f, 2.40f, 2.50f, 2.60f, 2.70f, 2.80f,
    2.90f, 3.00f, 3.10f, 3.20f, 3.40f, 3.60f, 3.80f, 4.00f
)

private val PARAGRAPH_SPACE_VALUES = (0..200 step 10).toList()

private val LINE_SPACE_VALUES = listOf(
    80, 81, 82, 83, 84, 85, 86, 87, 88, 89,
    90, 91, 92, 93, 94, 95, 96, 97, 98, 99,
    100, 101, 102, 103, 104, 105, 106, 107, 108, 109,
    110, 111, 112, 113, 114, 115, 116, 117, 118, 119,
    120, 125, 130, 135, 140, 145, 150, 155, 160, 165,
    170, 175, 180, 185, 190, 195, 200
)

/** Null for a picture of the user. */
private fun pageBackgroundLabel(id: String): StringResource? = when (id) {
    "bg_paper2" -> Res.string.old_paper2
    "bg_paper2_portrait" -> Res.string.old_paper2_portrait
    SettingsManager.BACKGROUND_NONE.id -> Res.string.solid_color
    else -> null
}
