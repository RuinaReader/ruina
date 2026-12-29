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

package org.eu.nl.syu.yareader.desktop.window

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.desktop.DesktopProgram
import org.eu.nl.syu.yareader.dictionary.WordLookup
import org.eu.nl.syu.yareader.settings.PropNames.App
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.ui.components.EditField
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsModel
import org.eu.nl.syu.yareader.ui.textOf
import org.jetbrains.compose.resources.stringResource

/** Looks up words where the user wants it. */
object Dictionary {
    /** Says it by itself if that isn't possible. @return whether the word is on its way */
    fun lookUp(program: DesktopProgram, settings: SRProperties, word: String): Boolean {
        val way = WordLookup.of(settings.getProperty(App.DICTIONARY))
        if (way == WordLookup.COMMAND) {
            val line = settings.getProperty(App.DICTIONARY_COMMAND).orEmpty()
            val command = WordLookup.commandOf(line, word, System.getProperty("user.home")) ?: return refuse(program, textOf(Res.string.dictionary_no_command))
            DesktopActions.current.run(command, onFailed = { refuse(program, textOf(Res.string.dictionary_command_failed, command.first())) })
            return true
        }
        val address = WordLookup.addressOf(way.address ?: settings.getProperty(App.DICTIONARY_ADDRESS).orEmpty(), word)
            ?: return refuse(program, textOf(Res.string.dictionary_no_address))
        return DesktopActions.current.browse(address) || refuse(program, textOf(Res.string.error_while_opening, address))
    }

    private fun refuse(program: DesktopProgram, reason: String): Boolean {
        program.services.showMessage(reason)
        return false
    }
}

/** What happens to a word that is looked up. */
@Composable
fun DictionarySettings(model: SettingsModel, onTry: (String) -> Unit, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val properties by model.properties.collectAsState()
    val current = WordLookup.of(properties.getProperty(App.DICTIONARY))
    ChapterScreen(stringResource(Res.string.dictionary), onBack, subtitle = stringResource(Res.string.dictionary_hint), showIncognitoStrip = showIncognitoStrip) {
        item {
            for (way in WordLookup.entries) {
                Way(way, isChosen = way == current, onChoose = { model.setSetting(App.DICTIONARY, way.id) })
                if (way != current) continue
                if (way == WordLookup.OWN_PAGE) Line(model, App.DICTIONARY_ADDRESS, stringResource(Res.string.dictionary_address), stringResource(Res.string.dictionary_address_hint, WordLookup.WORD))
                if (way == WordLookup.COMMAND) Line(model, App.DICTIONARY_COMMAND, stringResource(Res.string.dictionary_command_line), stringResource(Res.string.dictionary_command_hint))
            }
            val sample = stringResource(Res.string.dictionary_sample)
            ClickablePreference(
                title = stringResource(Res.string.dictionary_try),
                summary = stringResource(Res.string.dictionary_try_summary, sample),
                onClick = { onTry(sample) }
            )
        }
    }
}

@Composable
private fun Way(way: WordLookup, isChosen: Boolean, onChoose: () -> Unit) {
    val name = when (way) {
        WordLookup.GOOGLE -> "Google"
        WordLookup.WIKTIONARY -> "Wiktionary"
        WordLookup.OWN_PAGE -> stringResource(Res.string.dictionary_own_page)
        WordLookup.COMMAND -> stringResource(Res.string.dictionary_own_command)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = isChosen, role = Role.RadioButton, onClick = onChoose)
            .heightIn(min = 56.dp)
            .padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = isChosen, onClick = null)
        Text(name, style = MaterialTheme.typography.titleMedium)
    }
}

/** What the user types for it. It is stored while they do. */
@Composable
private fun Line(model: SettingsModel, setting: String, label: String, hint: String) {
    var text by rememberSaveable(setting) { mutableStateOf(model.properties.value.getProperty(setting).orEmpty()) }
    Column(Modifier.padding(start = CHAPTER_MARGIN + 38.dp, end = CHAPTER_MARGIN, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EditField(label, text, onValueChange = {
            text = it
            model.setSetting(setting, it)
        })
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
