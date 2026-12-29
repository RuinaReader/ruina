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

package org.eu.nl.syu.yareader.settings

/** A small store that is always in memory. Values are texts, numbers, yes or no, or sets of texts. */
interface KeyValueStore {

    /** A copy: later changes don't show in it. */
    val all: Map<String, Any?>

    operator fun contains(key: String): Boolean

    /** Null also if the value isn't a text. */
    fun getString(key: String): String?

    /**
     * Changes the given keys and no others, all at once; null removes one. Never give it everything from an older copy:
     * other parts of the app save on their own, and that would be undone.
     * @return false if it could not be written
     */
    fun change(values: Map<String, Any?>): Boolean

    fun change(vararg values: Pair<String, Any?>): Boolean = change(values.toMap())

    /** Like [change], but doesn't wait until it is written: for what is changed while somebody types. */
    fun changeSoon(vararg values: Pair<String, Any?>) {
        change(values.toMap())
    }
}

/** Settings of the app are texts, "1" and "0"; those of older versions may be anything. */
fun KeyValueStore.isOn(key: String, default: Boolean = false): Boolean = when (val value = all[key]) {
    is Boolean -> value
    is String -> value == "1" || value.equals("true", ignoreCase = true)
    is Number -> value.toInt() != 0
    else -> default
}
