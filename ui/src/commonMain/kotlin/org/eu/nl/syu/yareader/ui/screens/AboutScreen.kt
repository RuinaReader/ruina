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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.ui.components.besideWindowButtons
import org.eu.nl.syu.yareader.ui.components.IncognitoButton
import org.eu.nl.syu.yareader.ui.components.book.BackButton
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.platform.PageScrollbar
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.Bookplate
import org.eu.nl.syu.yareader.ui.components.book.Endpaper
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.ui.theme.LocalIsDarkTheme
import org.eu.nl.syu.yareader.ui.theme.LocalMarble
import org.jetbrains.compose.resources.stringResource

/** The page with the small print, behind the bookplate. */
@Composable
fun AboutScreen(
    version: String,
    buildType: String? = null,
    showIncognitoStrip: Boolean = false,
    onNavigateBack: () -> Unit,
    onReplayIntro: (() -> Unit)?,
    onOpenOpenSourceLicenses: () -> Unit
) {
    val links = LocalUriHandler.current
    val scroll = rememberScrollState()
    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(scroll).navigationBarsPadding().padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            Box(modifier = Modifier.fillMaxWidth().height(300.dp + statusBar), contentAlignment = Alignment.Center) {
                Endpaper(
                    LocalMarble.current, 2f,
                    strength = if (LocalIsDarkTheme.current) .55f else .8f,
                    modifier = Modifier.matchParentSize()
                )
                Bookplate(Modifier.padding(top = statusBar))
            }
            Text(
                text = listOfNotNull(
                    stringResource(Res.string.version_s, version),
                    buildType?.let { stringResource(Res.string.build_type_s, it) }
                ).joinToString("\n"),
                modifier = Modifier.padding(horizontal = 28.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Lineage(Modifier.widthIn(max = 520.dp).padding(horizontal = 36.dp, vertical = 28.dp))
            Column(modifier = Modifier.widthIn(max = 520.dp)) {
                HorizontalDivider(Modifier.padding(horizontal = 28.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ClickablePreference(
                    title = stringResource(Res.string.about_source_code),
                    summary = "github.com/RuinaReader/ruina",
                    onClick = { links.openUri("https://github.com/RuinaReader/ruina") }
                )
                HorizontalDivider(Modifier.padding(horizontal = 28.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ClickablePreference(
                    title = stringResource(Res.string.open_source_licenses),
                    summary = stringResource(Res.string.about_licenses_summary),
                    onClick = onOpenOpenSourceLicenses
                )
                if (onReplayIntro != null) {
                    HorizontalDivider(Modifier.padding(horizontal = 28.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    ClickablePreference(
                        title = stringResource(Res.string.about_replay_intro),
                        summary = stringResource(Res.string.about_replay_intro_summary),
                        onClick = onReplayIntro
                    )
                }
            }
        }
        PageScrollbar(scroll)
        BackButton(onNavigateBack, Modifier.statusBarPaddingIfHidden(showIncognitoStrip).padding(start = 12.dp, top = 8.dp))
        IncognitoButton(Modifier.align(Alignment.TopEnd).statusBarPaddingIfHidden(showIncognitoStrip).padding(top = 8.dp).besideWindowButtons(12.dp))
    }
}

/** Where the app comes from. The names in the text lead to their pages. */
@Composable
private fun Lineage(modifier: Modifier) {
    val pages = listOf(
        "LxReader" to "https://gitlab.com/coolreader-ng/lxreader",
        "CoolReader" to "https://github.com/buggins/coolreader",
        "GPLv3" to "https://www.gnu.org/licenses/gpl-3.0.html"
    )
    val text = stringResource(Res.string.about_lineage)
    val style = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    Text(
        text = buildAnnotatedString {
            var rest = text
            while (rest.isNotEmpty()) {
                val next = pages.filter { it.first in rest }.minByOrNull { rest.indexOf(it.first) }
                if (next == null) {
                    append(rest)
                    break
                }
                append(rest.substringBefore(next.first))
                withLink(LinkAnnotation.Url(next.second, style)) { append(next.first) }
                rest = rest.substringAfter(next.first)
            }
        },
        modifier = modifier,
        style = TextStyle(
            fontFamily = Literata, fontStyle = FontStyle.Italic, fontSize = 17.sp, lineHeight = 27.sp, textAlign = TextAlign.Center
        ),
        color = MaterialTheme.colorScheme.onBackground
    )
}
