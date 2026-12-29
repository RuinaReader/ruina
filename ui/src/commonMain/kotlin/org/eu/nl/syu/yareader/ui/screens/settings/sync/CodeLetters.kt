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

package org.eu.nl.syu.yareader.ui.screens.settings.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.sync.direct.ShortCode
import org.eu.nl.syu.yareader.ui.theme.Literata

/** The code in groups, each letter in its own box, as large as there is room. */
@Composable
internal fun Letters(letters: String, modifier: Modifier = Modifier) {
    // Read out one by one, and in groups
    val spoken = letters.chunked(ShortCode.GROUP).joinToString(", ") { it.toList().joinToString(" ") }
    Boxes(letters, modifier.clearAndSetSemantics { contentDescription = spoken })
}

/**
 * Where the code is typed. Everything that can't be in a code is left out, so it doesn't matter how it is typed.
 *
 * @param onChange gets what stands there now, or what was pasted, as it is.
 */
@Composable
internal fun LetterField(letters: String, onChange: (String) -> Unit, isWrong: Boolean, label: String, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    val interactions = remember { MutableInteractionSource() }
    val isFocused by interactions.collectIsFocusedAsState()
    LaunchedEffect(focus) { focus.requestFocus() }
    BasicTextField(
        // Always at the end: single boxes can't be chosen
        value = TextFieldValue(letters, TextRange(letters.length)),
        onValueChange = { if (it.text != letters) onChange(it.text) },
        modifier = modifier.focusRequester(focus).semantics { contentDescription = label },
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
        singleLine = true,
        interactionSource = interactions,
        decorationBox = { Boxes(letters, next = if (isFocused) letters.length else null, isWrong = isWrong) }
    )
}

/** @param next the box that is marked, because the next letter comes there. */
@Composable
private fun Boxes(letters: String, modifier: Modifier = Modifier, next: Int? = null, isWrong: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(7.dp)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until ShortCode.LENGTH) {
            if (i > 0 && i % ShortCode.GROUP == 0) Box(Modifier.weight(.4f))
            Box(
                Modifier.weight(1f).aspectRatio(.68f).background(colors.surfaceContainerHighest, shape)
                    .then(if (isWrong) Modifier.border(1.5.dp, colors.error, shape) else if (i == next) Modifier.border(2.dp, colors.primary, shape) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    letters.getOrNull(i)?.toString().orEmpty(), softWrap = false,
                    style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, fontFeatureSettings = "lnum"), color = colors.primary
                )
            }
        }
    }
}
