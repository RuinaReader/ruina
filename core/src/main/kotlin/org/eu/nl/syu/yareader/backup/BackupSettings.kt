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

package org.eu.nl.syu.yareader.backup

import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.MemoryStore
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.ReadingDefaults
import org.eu.nl.syu.yareader.settings.ScreenUnits
import org.eu.nl.syu.yareader.settings.SettingKind
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.settings.SettingsPrefs

/** What a backup has to know about the device it is made or restored on. */
interface BackupDevice {
    val screen: ScreenUnits

    /** Whether sizes in pixels can be exchanged with older apps, which are all on phones. */
    val isPhone: Boolean

    /**
     * What something is called here that has a name of its own: a font, a picture, a voice or an app.
     * @return null if it isn't here
     */
    suspend fun find(setting: String, name: String): String?
}

/**
 * The settings in a backup.
 *
 * @property values as they are stored. Keys have the same numbers on all systems, see Keys. In a file that was made on a
 *   phone there are also the sizes in pixels, for apps that don't know [sizes].
 * @property sizes in units of 1/160 inch, by the setting; empty in files before version 4
 */
class BackupSettings(val values: Map<String, Any>, val sizes: Map<String, Float>) {

    /** What has to be changed in the settings of this [device]. Everything else there stays as it is. */
    suspend fun changesFor(device: BackupDevice): Map<String, Any?> {
        val changes = HashMap<String, Any?>()
        for ((name, value) in values) {
            when (SettingKind.of(name)) {
                SettingKind.Ordinary, SettingKind.Key -> changes[name] = value
                SettingKind.Named -> device.findAll(name, "$value")?.let { changes[name] = it }
                SettingKind.Size -> if (device.isPhone && name !in sizes) changes[name] = value
                SettingKind.ThisDevice, null -> Unit
            }
        }
        val density = device.screen.dpToPx(1)
        for ((name, size) in sizes) {
            if (SettingKind.of(name) != SettingKind.Size || !size.isFinite() || size < 0) continue
            val pixels = size * density
            changes[name] = "${if (name in MARGINS) ReadingDefaults.nearestMargin(pixels) else pixels.roundToInt()}"
        }
        return changes
    }

    private suspend fun BackupDevice.findAll(setting: String, value: String): String? = when {
        value.isEmpty() -> value
        setting == PropNames.Engine.PROP_FALLBACK_FONT_FACES ->
            value.split(';').mapNotNull { name -> name.trim().ifEmpty { null }?.let { find(setting, it) } }.joinToString(";").ifEmpty { null }
        else -> find(setting, value)
    }

    companion object {
        private val MARGINS = setOf(
            PropNames.Engine.PROP_PAGE_MARGIN_TOP, PropNames.Engine.PROP_PAGE_MARGIN_BOTTOM,
            PropNames.Engine.PROP_PAGE_MARGIN_LEFT, PropNames.Engine.PROP_PAGE_MARGIN_RIGHT,
        )

        /** Those that may leave the [device]. */
        fun of(store: KeyValueStore, device: BackupDevice): BackupSettings {
            // After an update a backup can be made before anything else has read the settings
            val current = MemoryStore(store.all).also { SettingsManager.migrate(it) }.all
            val density = device.screen.dpToPx(1)
            val values = HashMap<String, Any>()
            val sizes = HashMap<String, Float>()
            for ((name, value) in current) {
                if (value == null) continue
                when (SettingKind.of(name)) {
                    SettingKind.Ordinary, SettingKind.Key, SettingKind.Named -> values[name] = value
                    SettingKind.Size -> {
                        value.toString().toFloatOrNull()?.let { sizes[name] = it / density }
                        if (device.isPhone) values[name] = value
                    }
                    SettingKind.ThisDevice, null -> Unit
                }
            }
            return BackupSettings(values, sizes)
        }

        /** Files before version 4 contain what was in the store then, also with older names. */
        internal fun read(values: Map<String, Any>, sizes: Map<String, Float>?, version: Int): BackupSettings {
            val store = MemoryStore(values)
            if (version < 4) SettingsManager.migrate(store) else SettingsPrefs.migrate(store)
            return BackupSettings(store.all.mapNotNull { (name, value) -> value?.let { name to it } }.toMap(), sizes.orEmpty())
        }
    }
}
