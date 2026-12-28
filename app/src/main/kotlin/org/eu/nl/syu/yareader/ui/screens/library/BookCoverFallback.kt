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

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.image.bookCoverFallbackBackgroundArgb
import org.eu.nl.syu.yareader.image.bookCoverFallbackForegroundArgb
import org.eu.nl.syu.yareader.image.bookCoverFallbackGlyph
import org.eu.nl.syu.yareader.models.BookInfo

@Composable
internal fun BookCoverFallback(
    bookInfo: BookInfo,
    // If provided, use this glyph instead of computing one locally. This allows
    // callers (for example BookCoverManager) to provide a canonical glyph so
    // UI and generated fallback bitmaps match.
    fallbackGlyphOverride: String? = null,
    modifier: Modifier = Modifier
) {
    val background = ComposeColor(bookCoverFallbackBackgroundArgb(bookInfo))
    val foreground = ComposeColor(bookCoverFallbackForegroundArgb(background.toArgb()))
    val glyph = fallbackGlyphOverride ?: bookCoverFallbackGlyph(bookInfo)

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = background,
        tonalElevation = 1.dp
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            val size = if (maxWidth < maxHeight) maxWidth else maxHeight
            Text(
                text = glyph,
                color = foreground,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = size.value.sp * 0.58f,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                ),
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}
