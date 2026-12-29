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

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences

/** A [KeyValueStore] in one of Android's preference files. */
class PreferencesStore(private val preferences: SharedPreferences) : KeyValueStore {

    constructor(context: Context, name: String) : this(context.getSharedPreferences(name, Context.MODE_PRIVATE))

    override val all: Map<String, Any?>
        get() = HashMap(preferences.all)

    override fun contains(key: String) = preferences.contains(key)

    override fun getString(key: String): String? = preferences.all[key] as? String

    @SuppressLint("ApplySharedPref") // The caller wants to know whether it is on the storage
    override fun change(values: Map<String, Any?>): Boolean {
        if (values.isEmpty()) return true
        return edited(values).commit()
    }

    override fun changeSoon(vararg values: Pair<String, Any?>) = edited(values.toMap()).apply()

    private fun edited(values: Map<String, Any?>): SharedPreferences.Editor {
        val editor = preferences.edit()
        for ((key, value) in values) {
            when (value) {
                null -> editor.remove(key)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstanceTo(LinkedHashSet<String>()))
                else -> editor.putString(key, value.toString())
            }
        }
        return editor
    }
}
