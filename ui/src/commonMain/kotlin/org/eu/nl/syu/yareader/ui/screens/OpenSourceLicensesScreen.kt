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

package org.eu.nl.syu.yareader.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.jetbrains.compose.resources.stringResource

@Composable
fun OpenSourceLicensesScreen(
    showIncognitoStrip: Boolean = false,
    onNavigateBack: () -> Unit,
    onComponentSelected: (String) -> Unit = {}
) {
    ChapterScreen(
        title = stringResource(Res.string.open_source_licenses),
        subtitle = stringResource(Res.string.license_aggregated_body),
        onBack = onNavigateBack,
        showIncognitoStrip = showIncognitoStrip
    ) {
        itemsIndexed(AppServices.current.licenses, key = { _, component -> component.id }) { index, component ->
            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = CHAPTER_MARGIN), color = MaterialTheme.colorScheme.outlineVariant)
            ClickablePreference(component.displayName, component.licenseName, onClick = { onComponentSelected(component.id) })
        }
    }
}
