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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.sync.direct.DirectSync
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ChapterActions
import org.eu.nl.syu.yareader.ui.theme.Literata

/** Books that are on another device only, to get them from there. */
@Composable
internal fun OtherBooksScreen(deviceName: String, books: List<DeviceSync.Elsewhere>, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    var picked by rememberSaveable { mutableStateOf(emptySet<String>()) }
    val count = books.count { it.fingerprint in picked }
    BackHandler(onBack = onBack)
    ChapterScreen(
        stringResource(R.string.other_books_title, deviceName), onBack, showIncognitoStrip = showIncognitoStrip,
        bar = {
            ChapterActions(
                if (count == 0) stringResource(R.string.other_books_get_all) else pluralStringResource(R.plurals.other_books_get, count, count),
                onAction = {
                    DirectSync.fetch(context, if (count == 0) books.map { it.fingerprint } else picked)
                    onBack()
                },
                onCancel = null, enabled = books.isNotEmpty()
            )
        }
    ) {
        items(books, key = { it.fingerprint }) { book ->
            val isPicked = book.fingerprint in picked
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(isPicked, role = Role.Checkbox) { picked = if (it) picked + book.fingerprint else picked - book.fingerprint }
                    .heightIn(min = 60.dp).padding(horizontal = CHAPTER_MARGIN, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(isPicked, onCheckedChange = null)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(book.title.ifBlank { stringResource(R.string.untitled) }, style = MaterialTheme.typography.titleMedium, fontFamily = Literata, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (book.authors.isNotBlank()) Text(book.authors, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
