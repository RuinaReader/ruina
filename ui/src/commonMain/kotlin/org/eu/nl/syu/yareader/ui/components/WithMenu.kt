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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import org.eu.nl.syu.yareader.ui.icons.Icons
import org.eu.nl.syu.yareader.ui.platform.hasMouse
import org.eu.nl.syu.yareader.ui.resources.Res
import org.eu.nl.syu.yareader.ui.resources.book_info
import org.eu.nl.syu.yareader.ui.resources.book_read
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

class MenuEntry(val label: StringResource, val icon: ImageVector, val isDangerous: Boolean = false, val onClick: () -> Unit)

/** What can be done with every book, wherever it is shown. */
fun bookMenu(onRead: () -> Unit, onShowInfo: () -> Unit) = listOf(
    MenuEntry(Res.string.book_read, Icons.AutoMirrored.Outlined.MenuBook, onClick = onRead),
    MenuEntry(Res.string.book_info, Icons.Outlined.Info, onClick = onShowInfo)
)

/** Gives [content] a menu for the right button of the mouse. Where there is none, nothing is added. */
@Composable
fun WithMenu(entries: () -> List<MenuEntry>, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (!hasMouse) return content()
    var place by remember { mutableStateOf<IntOffset?>(null) }
    Box(
        modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    // Before the content, which would take it for a click
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type != PointerEventType.Press || !event.buttons.isSecondaryPressed) continue
                    event.changes.forEach { it.consume() }
                    place = event.changes.first().position.round()
                }
            }
        }
    ) {
        content()
        place?.let { at ->
            Box(Modifier.offset { at }) {
                DropdownMenu(expanded = true, onDismissRequest = { place = null }) {
                    for (entry in entries()) {
                        val color = if (entry.isDangerous) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        DropdownMenuItem(
                            text = { Text(stringResource(entry.label), color = color) },
                            leadingIcon = { Icon(entry.icon, contentDescription = null, tint = if (entry.isDangerous) color else MaterialTheme.colorScheme.onSurfaceVariant) },
                            onClick = {
                                place = null
                                entry.onClick()
                            }
                        )
                    }
                }
            }
        }
    }
}
