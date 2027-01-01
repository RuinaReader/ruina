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

package org.eu.nl.syu.yareader.ui.theme

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Text for pictures, which are drawn away from the screen. All lengths are in pixels. */
class PrintedText(private val literata: FontFamily, private val fonts: FontFamily.Resolver) {

    /**
     * @param size of the letters. Compose can't draw text without a size.
     * @param line the height of a line, unspecified for that of the font.
     */
    fun layout(
        text: String, color: Color, size: Float, width: Int = Constraints.Infinity, lines: Int = 1,
        weight: FontWeight = FontWeight.SemiBold, family: FontFamily = literata, line: TextUnit = LINE
    ): TextLayoutResult = TextMeasurer(fonts, Density(1f), LayoutDirection.Ltr, 0).measure(
        text,
        TextStyle(color, size.coerceAtLeast(1f).sp, weight, fontFamily = family, textAlign = TextAlign.Center, lineHeight = line),
        TextOverflow.Ellipsis, maxLines = lines,
        constraints = if (width == Constraints.Infinity) Constraints() else Constraints.fixedWidth(width)
    )

    /** Words in any style. One sp is one pixel. */
    fun layout(text: AnnotatedString, style: TextStyle, width: Int, lines: Int = Int.MAX_VALUE): TextLayoutResult =
        TextMeasurer(fonts, Density(1f), LayoutDirection.Ltr, 0)
            .measure(text, style, TextOverflow.Ellipsis, maxLines = lines, constraints = Constraints.fixedWidth(width))

    private companion object {
        /** A little closer than Literata has it. */
        val LINE = 1.45f.em
    }
}

/** Draws on the picture. One dp is one pixel there. */
fun ImageBitmap.draw(block: DrawScope.() -> Unit) = CanvasDrawScope()
    .draw(Density(1f), LayoutDirection.Ltr, Canvas(this), Size(width.toFloat(), height.toFloat()), block)
