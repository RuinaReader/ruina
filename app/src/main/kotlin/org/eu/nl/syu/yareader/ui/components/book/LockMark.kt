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

package org.eu.nl.syu.yareader.ui.components.book

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.stringResource

/**
 * A lock in the top left corner of the cover of an encrypted book.
 *
 * @property description what it means, for those who can't see it.
 */
@Stable
internal class LockMark(private val lock: VectorPainter, private val disc: Color, private val ink: Color, val description: String) {
    private val tint = ColorFilter.tint(ink)

    /** @param corner the top left corner of the cover. */
    fun draw(scope: DrawScope, corner: Offset, coverWidth: Float) = with(scope) {
        val radius = (coverWidth * .11f).coerceIn(9.dp.toPx(), 18.dp.toPx())
        val center = corner + Offset(radius * 1.45f, radius * 1.45f)
        drawCircle(Color.Black, radius, center + Offset(0f, 1.dp.toPx()), alpha = .22f)
        drawCircle(disc, radius, center)
        val side = radius * 1.25f
        translate(center.x - side / 2, center.y - side / 2) {
            with(lock) { draw(Size(side, side), colorFilter = tint) }
        }
    }
}

/** @return null if the book can be read. */
@Composable
internal fun rememberLockMark(isEncrypted: Boolean): LockMark? {
    if (!isEncrypted) return null
    val lock = rememberVectorPainter(Icons.Filled.Lock)
    val disc = MaterialTheme.colorScheme.surfaceContainerHighest
    val ink = MaterialTheme.colorScheme.primary
    val description = stringResource(Res.string.encrypted_book)
    return remember(lock, disc, ink, description) { LockMark(lock, disc, ink, description) }
}
