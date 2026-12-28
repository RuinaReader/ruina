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

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.LocalAppIcon
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.components.book.BookColors
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.ui.theme.LocalIsDarkTheme

/** The last tab. It looks like the inside of a cover, where the owner of a book glues their bookplate. */
@Composable
internal fun MoreScreen(
    incognitoMode: Boolean,
    onToggleIncognito: () -> Unit,
    onShowBookmarks: () -> Unit,
    onShowHistory: () -> Unit,
    onShowSettings: () -> Unit,
    onShowAbout: () -> Unit,
    onShowDebug: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Box(modifier = Modifier.fillMaxWidth().height(272.dp), contentAlignment = Alignment.Center) {
            Endpaper(
                BookColors.HOUSE.marble, 2f,
                strength = if (LocalIsDarkTheme.current) .55f else .8f,
                modifier = Modifier.matchParentSize()
            )
            Bookplate()
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = incognitoMode, role = Role.Switch, onValueChange = { onToggleIncognito() })
                .padding(horizontal = 28.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.VisibilityOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stringResource(R.string.incognito_mode), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(R.string.incognito_mode_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = incognitoMode, onCheckedChange = null)
        }
        MoreRow(stringResource(R.string.action_bookmarks), Icons.Outlined.BookmarkBorder, onShowBookmarks)
        MoreRow(stringResource(R.string.reading_history), Icons.Outlined.History, onShowHistory)
        MoreRow(stringResource(R.string.action_settings), Icons.Outlined.Settings, onShowSettings)
        MoreRow(stringResource(R.string.title_activity_about), Icons.Outlined.Info, onShowAbout)
        if (BuildConfig.DEBUG) MoreRow(stringResource(R.string.title_debug), Icons.Outlined.BugReport, onShowDebug)
    }
}

/** Printed in the colors of the chosen icon. */
@Composable
internal fun Bookplate(modifier: Modifier = Modifier) {
    val icon = LocalAppIcon.current
    val paper = colorResource(icon.background)
    val ink = colorResource(icon.ink)
    Column(
        modifier = modifier
            .shadow(6.dp, RectangleShape)
            .background(paper)
            .padding(5.dp)
            .border(2.dp, ink)
            .padding(5.dp)
            .border(1.dp, ink.copy(alpha = .6f))
            .padding(horizontal = 30.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = "EX LIBRIS", color = ink, style = TextStyle(fontFamily = Literata, fontSize = 13.sp, letterSpacing = 3.sp))
        Box(modifier = Modifier.size(width = 104.dp, height = 96.dp), contentAlignment = Alignment.Center) {
            // The drawing has the empty edge of an icon around it
            Image(painterResource(icon.mark), contentDescription = null, modifier = Modifier.requiredSize(188.dp))
        }
        Text(
            text = stringResource(R.string.app_name),
            color = ink,
            style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        )
    }
}

@Composable
private fun MoreRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(horizontal = 28.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text = label, style = MaterialTheme.typography.titleMedium)
    }
}
