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

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.platform.LocalContext
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import org.jetbrains.compose.resources.stringResource

/** The icon on the home screen, which is also on the bookplate in the app. */
@Composable
internal fun AppIconSettings(viewModel: SettingsViewModel, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val properties by viewModel.properties.collectAsState()
    val current = AppIcon.of(properties.getProperty(PropNames.App.APP_ICON))
    ChapterScreen(
        title = stringResource(Res.string.app_icon),
        onBack = onBack,
        subtitle = stringResource(Res.string.app_icon_summary),
        showIncognitoStrip = showIncognitoStrip
    ) {
        for ((title, icons) in listOf(Res.string.app_icon_colors to AppIcon.COLORS, Res.string.app_icon_pride to AppIcon.PRIDE)) {
            item { ChapterSection(stringResource(title)) }
            item { IconGrid(icons, current, onSelect = {
                viewModel.setSetting(PropNames.App.APP_ICON, it.code)
                // The other devices show it
                DeviceSync.current.request()
            }) }
        }
    }
}

@Composable
private fun IconGrid(icons: List<AppIcon>, current: AppIcon, onSelect: (AppIcon) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN - 8.dp)) {
        val columns = (maxWidth / 80.dp).toInt().coerceIn(2, 6)
        Column(Modifier.selectableGroup()) {
            for (row in icons.chunked(columns)) {
                Row {
                    for (icon in row) IconSample(icon, icon == current, { onSelect(icon) }, Modifier.weight(1f))
                    if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
                }
            }
        }
    }
}

@Composable
private fun IconSample(icon: AppIcon, isSelected: Boolean, onSelect: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 2.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .border(if (isSelected) 3.dp else 0.dp, if (isSelected) colors.primary else colors.background, RoundedCornerShape(21.dp))
                .padding(5.dp)
                .size(62.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(icon.background),
            contentAlignment = Alignment.Center
        ) {
            // The home screen also cuts off the outer part of an icon
            Image(painterResource(icon.mark), contentDescription = null, modifier = Modifier.requiredSize(62.dp * 1.5f))
        }
        Text(
            text = stringResource(icon.title),
            style = MaterialTheme.typography.labelLarge,
            color = if (isSelected) colors.primary else colors.onBackground,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}
