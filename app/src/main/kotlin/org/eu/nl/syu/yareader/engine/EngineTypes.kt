/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.engine

/** Result of [EngineDocument.updateCache]. */
enum class CacheUpdateResult {
    /** All data is saved */
    DONE,

    /** Interrupted by the timeout, call again to continue */
    TIMEOUT,

    ERROR
}

enum class EngineFontFamily {
    ANY,
    SERIF,
    SANS_SERIF,
    CURSIVE,
    FANTASY,
    MONOSPACE
}

enum class BatteryCharger {
    None, AC, USB, Wireless
}

enum class BatteryState {
    NoBattery, Discharging, Charging
}

/**
 * How an engine parses and lays out a book. Stored per book, so that an update of the engine
 * does not move the positions in books that were opened before.
 *
 * The numbers have a meaning only for the engine that made them, but the engine is not stored with them:
 * a build with another engine gets the numbers of the previous one. The [domVersion] 0 is reserved for
 * a legacy mode with [blockRenderingFlags] 0, and 0 also means "not set" when a saved book is updated.
 */
data class EngineRenderingMode(
    val domVersion: Int,
    val blockRenderingFlags: Int
)
