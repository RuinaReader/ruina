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

/** Settings that are nowhere else, such as those of a file. */
class MemoryStore(values: Map<String, Any?> = emptyMap()) : KeyValueStore {
    constructor(vararg values: Pair<String, Any?>) : this(values.toMap())

    private val map = HashMap(values)

    override val all: Map<String, Any?> get() = HashMap(map)
    override fun contains(key: String) = key in map
    override fun getString(key: String) = map[key] as? String

    override fun change(values: Map<String, Any?>): Boolean {
        for ((key, value) in values) if (value == null) map.remove(key) else map[key] = value
        return true
    }
}
