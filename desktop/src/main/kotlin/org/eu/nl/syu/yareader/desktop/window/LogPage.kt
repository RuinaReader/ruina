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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.desktop.platform.ProgramLog
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.stringResource

/** What the program has logged since it was started, the newest line first. */
@Composable
fun LogPage(log: ProgramLog, version: String, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val count by log.count.collectAsState()
    val lines = remember(count) { log.lines().asReversed() }
    ChapterScreen(stringResource(Res.string.program_log), onBack, subtitle = stringResource(Res.string.program_log_hint), showIncognitoStrip = showIncognitoStrip) {
        item {
            Row(Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = { DesktopActions.current.copy(report(log, version)) }) { Text(stringResource(Res.string.program_log_copy)) }
                // Only there once a log was written to a file
                if (remember { log.folder.isDirectory }) {
                    OutlinedButton(onClick = { DesktopActions.current.browse(log.folder.path) }) { Text(stringResource(Res.string.program_log_folder)) }
                }
            }
            if (lines.isEmpty()) Text(
                stringResource(Res.string.program_log_empty),
                Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 20.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(lines) { line ->
            SelectionContainer {
                Text(
                    line.toString(),
                    Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = when {
                        line.priority >= SRLog.ERROR -> MaterialTheme.colorScheme.error
                        line.priority == SRLog.WARN -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

/** With what everybody asks first who is told about a problem. */
private fun report(log: ProgramLog, version: String): String {
    fun property(name: String) = System.getProperty(name).orEmpty()
    val desktop = listOf("XDG_CURRENT_DESKTOP", "XDG_SESSION_TYPE").mapNotNull(System::getenv).joinToString(", ")
    return "Ruina $version, ${property("os.name")} ${property("os.version")} (${property("os.arch")}), Java ${property("java.version")}, $desktop\n\n" +
        log.lines().joinToString("\n")
}
