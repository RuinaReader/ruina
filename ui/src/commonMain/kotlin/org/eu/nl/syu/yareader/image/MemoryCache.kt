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

package org.eu.nl.syu.yareader.image

/** Keeps what was used last. */
class MemoryCache<K : Any, V : Any>(private val limit: Int, private val sizeOf: (V) -> Int = { 1 }) {
    private val values = LinkedHashMap<K, V>(16, .75f, true)
    private var size = 0

    @Synchronized
    operator fun get(key: K): V? = values[key]

    @Synchronized
    operator fun set(key: K, value: V) {
        values.put(key, value)?.let { size -= sizeOf(it) }
        size += sizeOf(value)
        val oldest = values.entries.iterator()
        while (size > limit && oldest.hasNext()) {
            size -= sizeOf(oldest.next().value)
            oldest.remove()
        }
    }

    @Synchronized
    fun remove(key: K): V? = values.remove(key)?.also { size -= sizeOf(it) }

    @Synchronized
    fun clear() {
        values.clear()
        size = 0
    }
}
