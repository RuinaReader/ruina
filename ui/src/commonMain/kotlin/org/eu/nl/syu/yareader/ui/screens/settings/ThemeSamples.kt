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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.settings.SettingsManager

/** The themes of the app as pages of a book. */
@Composable
fun ThemeSamples(current: String?, onSelect: (SettingsManager.Theme) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        for (theme in SUPPORTED_THEMES) {
            ThemeSample(theme, current == theme.name, { onSelect(theme) }, Modifier.weight(1f).widthIn(max = 150.dp))
        }
    }
}

/** A page of a book in the light, in the dark, or half and half. */
@Composable
private fun ThemeSample(theme: SettingsManager.Theme, selected: Boolean, onSelect: () -> Unit, modifier: Modifier) {
    val frame = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier = modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(.72f)) {
            val corner = CornerRadius(6.dp.toPx())
            fun page(paper: Color, ink: Color) {
                drawRoundRect(paper, cornerRadius = corner)
                val left = size.width * .16f
                val line = 3.dp.toPx()
                drawRect(ink, Offset(size.width * .32f, size.height * .15f), Size(size.width * .36f, line * 1.6f))
                for (i in 0 until 8) {
                    val width = size.width * if (i == 3 || i == 7) .4f else .68f
                    drawRect(ink.copy(alpha = .55f), Offset(left, size.height * (.3f + i * .078f)), Size(width, line * .8f))
                }
            }
            if (theme != SettingsManager.Theme.DARK) page(Color(0xFFF8F1E1), Color(0xFF2A2319))
            if (theme == SettingsManager.Theme.DARK) page(Color(0xFF15171D), Color(0xFFC6C9D1))
            if (theme == SettingsManager.Theme.DAYNIGHT) {
                val night = Path().apply {
                    moveTo(size.width, 0f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                clipPath(night) { page(Color(0xFF15171D), Color(0xFFC6C9D1)) }
            }
            val width = (if (selected) 3.dp else 1.dp).toPx()
            drawRoundRect(
                frame, Offset(width / 2, width / 2), Size(size.width - width, size.height - width), corner, style = Stroke(width)
            )
        }
        Text(
            text = stringResource(theme.nameResId),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center
        )
    }
}
