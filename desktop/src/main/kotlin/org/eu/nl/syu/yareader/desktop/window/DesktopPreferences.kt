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
@file:Suppress("FunctionName")

package org.eu.nl.syu.yareader.desktop.window

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.eu.nl.syu.yareader.core.SRLog
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.exceptions.DBusException
import org.freedesktop.dbus.exceptions.DBusExecutionException
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.Variant

/** What the user has told the desktop about how programs should look, from its portal. */
class DesktopPreferences : AutoCloseable {
    private val _isDark = MutableStateFlow<Boolean?>(null)

    /** Null if the desktop doesn't say. */
    val isDark: StateFlow<Boolean?> = _isDark.asStateFlow()

    /** What says that nothing should move without need: each desktop has a name of its own for it. */
    private val stillness = MutableStateFlow(emptySet<Key>())
    val areAnimationsOn: Boolean get() = stillness.value.isEmpty()

    private var bus: DBusConnection? = null

    private data class Key(val group: String, val name: String)

    /** Follows the changes from now on. It asks other programs: not for the thread of the window. */
    fun start() {
        val address = System.getenv("DBUS_SESSION_BUS_ADDRESS") ?: return
        try {
            val bus = DBusConnectionBuilder.forAddress(address).withShared(false).build().also { bus = it }
            bus.addSigHandler(PortalSettings.SettingChanged::class.java) { use(Key(it.group, it.key), it.value) }
            val portal = bus.getRemoteObject("org.freedesktop.portal.Desktop", "/org/freedesktop/portal/desktop", PortalSettings::class.java)
            for (key in listOf(DARK, REDUCED_MOTION, GNOME_ANIMATIONS, KDE_ANIMATIONS)) {
                try {
                    use(key, portal.Read(key.group, key.name))
                } catch (_: DBusExecutionException) {
                    // Another desktop's
                }
            }
        } catch (e: DBusException) {
            log.warn("the desktop doesn't tell its preferences", e)
        } catch (e: DBusExecutionException) {
            log.warn("the desktop doesn't tell its preferences", e)
        }
    }

    private fun use(key: Key, answer: Variant<*>) {
        var value: Any? = answer
        while (value is Variant<*>) value = value.value
        val isStill = when (key) {
            DARK -> {
                _isDark.value = when ((value as? Number)?.toInt()) {
                    1 -> true
                    2 -> false
                    else -> null
                }
                return
            }
            REDUCED_MOTION -> (value as? Number)?.toInt() == 1
            GNOME_ANIMATIONS -> value == false
            KDE_ANIMATIONS -> value?.toString()?.toFloatOrNull() == 0f
            else -> return
        }
        synchronized(this) { stillness.value = if (isStill) stillness.value + key else stillness.value - key }
    }

    override fun close() {
        try {
            bus?.disconnect()
        } catch (e: Exception) {
            log.debug("the bus was gone already: $e")
        }
    }

    private companion object {
        val log = SRLog.create("preferences")
        val DARK = Key("org.freedesktop.appearance", "color-scheme")
        val REDUCED_MOTION = Key("org.freedesktop.appearance", "reduced-motion")
        val GNOME_ANIMATIONS = Key("org.gnome.desktop.interface", "enable-animations")
        val KDE_ANIMATIONS = Key("org.kde.kdeglobals.KDE", "AnimationDurationFactor")
    }
}

/** Public, because the library uses it by reflection. */
@DBusInterfaceName("org.freedesktop.portal.Settings")
interface PortalSettings : DBusInterface {
    fun Read(group: String, name: String): Variant<*>

    class SettingChanged(path: String, val group: String, val key: String, val value: Variant<*>) : DBusSignal(path, group, key, value)
}
