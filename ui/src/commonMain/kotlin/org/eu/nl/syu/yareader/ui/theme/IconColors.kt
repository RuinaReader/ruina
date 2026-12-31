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

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import org.eu.nl.syu.yareader.AppIcon
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * What an icon lends to the app, for those who want both to match. The colours come from its drawing.
 *
 * @property marble the paper on top of the pages that aren't about a book.
 */
@Immutable
class IconColors(val tint: BookTint, val marble: IntArray) {
    private constructor(ground: Long, accent: Long, vararg paper: Long) :
        this(BookTint(ground.toInt(), accent.toInt()), paper.map { it.toInt() }.toIntArray())

    companion object {
        /** Every icon has its own, so a new one doesn't compile without. */
        private fun colorsOf(icon: AppIcon) = when (icon) {
            AppIcon.MIDNIGHT -> IconColors(0xFF1B2438, 0xFFC39A54, 0xFF3A4A6E, 0xFFE9E2D3, 0xFFC39A54, 0xFFCFC6B8, 0xFF87704A)
            AppIcon.ONYX -> IconColors(0xFF1A1918, 0xFFA98A55, 0xFF4A4540, 0xFFCFC6B4, 0xFFA98A55, 0xFFE3DCCD, 0xFF8E887C)
            AppIcon.HARBOUR -> IconColors(0xFF27435F, 0xFF8DB2CC, 0xFF3F6180, 0xFFE2E8EA, 0xFF8DB2CC, 0xFFBFCBD4, 0xFF688AA5)
            AppIcon.FOREST -> IconColors(0xFF23382F, 0xFF94AE78, 0xFF3F5E50, 0xFFE3E5D6, 0xFF94AE78, 0xFFC5CDB8, 0xFF6B845E)
            AppIcon.CRIMSON -> IconColors(0xFF5B1F24, 0xFFD0806A, 0xFF8A3A3E, 0xFFEEDFD3, 0xFFD0806A, 0xFFD9BDB4, 0xFFA65D51)
            AppIcon.PLUM -> IconColors(0xFF33283F, 0xFFA68CC4, 0xFF594C6E, 0xFFE4DDE8, 0xFFA68CC4, 0xFFCBC1D3, 0xFF7D6894)
            AppIcon.WALNUT -> IconColors(0xFF3A2A1E, 0xFFC08A4A, 0xFF664B31, 0xFFE8DCC6, 0xFFC08A4A, 0xFFCDBDA5, 0xFF90673A)
            AppIcon.RUST -> IconColors(0xFF8A4526, 0xFFB0572F, 0xFFA65B38, 0xFFF2E6D6, 0xFFE6B077, 0xFFDCC0AC, 0xFFC5895A)
            AppIcon.OCHRE -> IconColors(0xFFD2AC55, 0xFFB98A2A, 0xFFD2AC55, 0xFFF8EFD8, 0xFF8A6D35, 0xFFEAD7A9, 0xFFB59046)
            AppIcon.LINEN -> IconColors(0xFFE6E1D7, 0xFF9C8050, 0xFFCFC6B6, 0xFFF3EFE7, 0xFFB7A381, 0xFFDDD6C9, 0xFF9A958C)
            // The paper has the colours of the flag, in their order
            AppIcon.RAINBOW -> IconColors(0xFF1B1B33, 0xFF8A2BA8, 0xFFE40303, 0xFFFF8C00, 0xFFFFED00, 0xFF008026, 0xFF004DFF, 0xFF8A2BA8)
            AppIcon.TRANS -> IconColors(0xFF24304F, 0xFF5BCEFA, 0xFF5BCEFA, 0xFFF5A9B8, 0xFFFFFFFF, 0xFFF5A9B8)
            AppIcon.NONBINARY -> IconColors(0xFF5B4B80, 0xFF9C59D1, 0xFFFCF434, 0xFFFFFFFF, 0xFF9C59D1, 0xFF2C2C2C)
            AppIcon.LESBIAN -> IconColors(0xFF3A1230, 0xFFD162A4, 0xFFD52D00, 0xFFFF9A56, 0xFFFFFFFF, 0xFFD162A4, 0xFFA30262)
            AppIcon.GAY_MEN -> IconColors(0xFF10263A, 0xFF26CEAA, 0xFF078D70, 0xFF26CEAA, 0xFF98E8C1, 0xFFFFFFFF, 0xFF7BADE2, 0xFF5049CC, 0xFF3D1A78)
            AppIcon.BI -> IconColors(0xFF1C1638, 0xFFD60270, 0xFFD60270, 0xFF9B4F96, 0xFF0038A8, 0xFF9B4F96)
            AppIcon.PAN -> IconColors(0xFF2B1B3D, 0xFFFF218C, 0xFFFF218C, 0xFFFFD800, 0xFF21B1FF)
            AppIcon.ACE -> IconColors(0xFF5C4A6E, 0xFF800080, 0xFF2C2C2C, 0xFFA3A3A3, 0xFFFFFFFF, 0xFF800080)
        }

        private val all = AppIcon.entries.associateWith(::colorsOf)

        fun of(icon: AppIcon): IconColors = all.getValue(icon)
    }
}

/** Paper in the colours of the app: they are close to each other, because it lies behind a title and not around a book. */
fun ColorScheme.marble(): IntArray = listOf(
    primaryContainer, lerp(background, onBackground, .06f), lerp(primary, primaryContainer, .45f), secondaryContainer, tertiaryContainer
).map { it.toArgb() }.toIntArray()

/** The same paper without colour. */
internal fun IntArray.gray(): IntArray = map { Color(it).gray().toArgb() }.toIntArray()

/** The gray that is as light as this color. */
internal fun Color.gray(): Color {
    val light = (luminance().pow(1 / 2.2f) * 255).roundToInt()
    return Color(light, light, light)
}

/** The marbled paper of the pages that aren't about a book. It is empty if the user wants none. */
val LocalMarble = staticCompositionLocalOf { intArrayOf() }
