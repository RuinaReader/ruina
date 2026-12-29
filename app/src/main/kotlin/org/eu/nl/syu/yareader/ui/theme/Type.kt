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

package org.eu.nl.syu.yareader.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.R

/** The face of printed things: titles, quotes, page numbers. The controls stay in the system font. */
val Literata = FontFamily(
    Font(R.font.literata_regular, FontWeight.Normal),
    Font(R.font.literata_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.literata_semibold, FontWeight.SemiBold)
)

val Typography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = Literata),
        displayMedium = displayMedium.copy(fontFamily = Literata),
        displaySmall = displaySmall.copy(fontFamily = Literata),
        headlineLarge = headlineLarge.copy(fontFamily = Literata),
        headlineMedium = headlineMedium.copy(fontFamily = Literata),
        headlineSmall = headlineSmall.copy(fontFamily = Literata),
        titleLarge = titleLarge.copy(fontFamily = Literata),
        // Material spaces the letters of running text wider than print does
        titleMedium = titleMedium.copy(letterSpacing = 0.sp),
        bodyLarge = bodyLarge.copy(letterSpacing = 0.sp),
        bodyMedium = bodyMedium.copy(letterSpacing = .05.sp),
        bodySmall = bodySmall.copy(letterSpacing = .15.sp)
    )
}
