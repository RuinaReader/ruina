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

package org.eu.nl.syu.yareader.ui.screens.licenses

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.theme.Literata

@Composable
fun LicenseDetailScreen(license: LicenseEntry, onNavigateBack: () -> Unit) {
    // Some are very long: only the paragraphs in view are laid out
    val paragraphs by produceState(emptyList<String>(), license.assetFileName) {
        value = withContext(Dispatchers.IO) {
            AppServices.current.readLicense(license.assetFileName).split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
        }
    }
    ChapterScreen(title = license.displayName, subtitle = license.licenseName, onBack = onNavigateBack) {
        items(paragraphs) { paragraph ->
            SelectionContainer {
                Text(
                    text = paragraph,
                    modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 7.dp),
                    style = TextStyle(fontFamily = Literata, fontSize = 15.sp, lineHeight = 23.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
