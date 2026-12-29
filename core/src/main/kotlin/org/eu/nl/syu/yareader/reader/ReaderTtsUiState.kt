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

package org.eu.nl.syu.yareader.reader

data class ReaderTtsUiState(
    val isActive: Boolean = false,
    val isSpeaking: Boolean = false,
    val volume: Int = 0,
    val maxVolume: Int = 100,
    val speechRate: Float = 1.0f,
    /** What the voices can do */
    val speechRates: ClosedFloatingPointRange<Float> = 0.3f..3.5f
)
