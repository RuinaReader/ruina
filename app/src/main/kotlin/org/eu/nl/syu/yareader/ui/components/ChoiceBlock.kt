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

package org.eu.nl.syu.yareader.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

internal class Choice(
    val label: String, val color: Color, val textColor: Color, val isEnabled: Boolean = true, val icon: ImageVector? = null, val onClick: () -> Unit
)

/**
 * The answers of a dialog as one block, below each other. For three or more: two fit next to each other as usual.
 *
 * What does nothing belongs at the bottom, where it is hit by accident most easily, and never what can't be undone.
 *
 * @param head what the choices are about, as the first part of the block.
 */
@Composable
internal fun ChoiceBlock(vararg choices: Choice, modifier: Modifier = Modifier, head: (@Composable () -> Unit)? = null) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (head != null) Surface(
            shape = RoundedCornerShape(topStart = OUTER, topEnd = OUTER, bottomStart = INNER, bottomEnd = INNER),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth(),
            content = head
        )
        choices.forEachIndexed { index, choice ->
            val top = if (index == 0 && head == null) OUTER else INNER
            val bottom = if (index == choices.lastIndex) OUTER else INNER
            Segment(choice, RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom), Modifier.fillMaxWidth())
        }
    }
}

/** The same, but next to each other: for two or three short ones. */
@Composable
internal fun ChoiceLine(vararg choices: Choice, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        choices.forEachIndexed { index, choice ->
            val start = if (index == 0) OUTER else INNER
            val end = if (index == choices.lastIndex) OUTER else INNER
            Segment(choice, RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end), Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun Segment(choice: Choice, shape: Shape, modifier: Modifier) {
    Button(
        onClick = choice.onClick,
        enabled = choice.isEnabled,
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = choice.color, contentColor = choice.textColor),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = 56.dp)
    ) {
        if (choice.icon != null) Icon(choice.icon, contentDescription = null, modifier = Modifier.padding(end = 10.dp).size(20.dp))
        Text(
            text = choice.label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
    }
}

private val OUTER = 24.dp
private val INNER = 6.dp
