/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.stringResource

/**
 * @param engines what can speak, with their names
 * @param problem why nothing can be spoken now, null if all is well
 * @param speeds null if the speed can only be changed while reading
 * @param onImport asks for a dictionary of pronunciations
 */
@Composable
fun ReadAloudSettings(
    properties: SRProperties,
    engine: String?,
    engines: Map<String, String>,
    languages: Map<String, String>,
    voices: Map<String, String>,
    onEngine: (String) -> Unit,
    onLanguage: (String) -> Unit,
    onVoice: (String) -> Unit,
    onSetting: (name: String, value: String) -> Unit,
    onImport: () -> Unit,
    showIncognitoStrip: Boolean,
    onBack: () -> Unit,
    problem: String? = null,
    speeds: ClosedFloatingPointRange<Float>? = null
) {
    ChapterScreen(stringResource(Res.string.read_aloud), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            if (problem != null) Text(
                problem, Modifier.padding(horizontal = PREFERENCE_MARGIN, vertical = 12.dp),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium
            )
            ListPreference(
                title = stringResource(Res.string.options_tts_engine),
                currentValue = engine,
                entries = engines,
                onValueChange = onEngine
            )
            if (speeds != null) SpeedPreference(properties.getFloat(PropNames.App.TTS_SPEED, 1f), speeds) {
                onSetting(PropNames.App.TTS_SPEED, it.toString())
            }
            SwitchPreference(
                title = stringResource(Res.string.options_tts_autoset_language),
                checked = properties.getBool(PropNames.App.TTS_USE_DOC_LANG, true),
                onCheckedChange = { onSetting(PropNames.App.TTS_USE_DOC_LANG, if (it) "1" else "0") }
            )
            ListPreference(
                title = stringResource(Res.string.options_tts_language),
                currentValue = properties.getProperty(PropNames.App.TTS_FORCE_LANGUAGE),
                entries = languages,
                onValueChange = onLanguage
            )
            ListPreference(
                title = stringResource(Res.string.options_tts_voice),
                currentValue = properties.getProperty(PropNames.App.TTS_VOICE),
                entries = voices,
                onValueChange = onVoice
            )
            ChapterSection(title = stringResource(Res.string.dictionaries))
            SwitchPreference(
                title = stringResource(Res.string.options_tts_use_dictionary),
                checked = properties.getBool(PropNames.App.TTS_USE_DICTIONARY, true),
                onCheckedChange = { onSetting(PropNames.App.TTS_USE_DICTIONARY, if (it) "1" else "0") }
            )
            ClickablePreference(
                title = stringResource(Res.string.import_dictionary),
                summary = stringResource(Res.string.tap_to_import_dictionary),
                onClick = onImport
            )
        }
    }
}

@Composable
private fun SpeedPreference(speed: Float, speeds: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    var shown by remember(speed) { mutableFloatStateOf(speed.coerceIn(speeds)) }
    Column(Modifier.padding(horizontal = PREFERENCE_MARGIN, vertical = 12.dp)) {
        Text(stringResource(Res.string.speech_speed), style = MaterialTheme.typography.titleMedium)
        Text("%.2f".format(shown), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        Slider(shown, { shown = ((it * 20).roundToInt() / 20f).coerceIn(speeds) }, valueRange = speeds, onValueChangeFinished = { onChange(shown) })
    }
}
