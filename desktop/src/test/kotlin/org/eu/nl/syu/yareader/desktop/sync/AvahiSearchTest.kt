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

package org.eu.nl.syu.yareader.desktop.sync

import java.net.NetworkInterface
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.exceptions.DBusException
import org.freedesktop.dbus.interfaces.DBus
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeNoException
import org.junit.Assume.assumeTrue
import org.junit.Test

/** With the Avahi of this computer, if it has one. */
class AvahiSearchTest {
    @Test
    fun twoDevicesFindEachOther() {
        assumeTrue(NetworkInterface.networkInterfaces().anyMatch { it.isUp && !it.isLoopback && it.supportsMulticast() })
        fun connect() = try {
            DBusConnectionBuilder.forSystemBus().withShared(false).build().also { bus ->
                assumeTrue(bus.getRemoteObject("org.freedesktop.DBus", "/", DBus::class.java).NameHasOwner("org.freedesktop.Avahi"))
            }
        } catch (e: DBusException) {
            assumeNoException(e)
            throw e
        }
        val one = "a1".repeat(32)
        val other = "b2".repeat(32)
        val foundByOne = LinkedBlockingQueue<Pair<String, String>>()
        val foundByOther = LinkedBlockingQueue<Pair<String, String>>()
        connect().use { bus ->
            connect().use { otherBus ->
                AvahiSearch(bus, one, 47001) { key, at -> foundByOne += key to at }.use {
                    AvahiSearch(otherBus, other, 47002) { key, at -> foundByOther += key to at }.use {
                        assertEquals("47002", foundByOne.await(other).substringAfterLast(':'))
                        assertEquals("47001", foundByOther.await(one).substringAfterLast(':'))
                    }
                }
            }
        }
    }

    /** There may be real devices in this network too. */
    private fun LinkedBlockingQueue<Pair<String, String>>.await(key: String): String {
        while (true) {
            val (found, at) = checkNotNull(poll(10, TimeUnit.SECONDS)) { "nothing was found" }
            if (key.startsWith(found)) return at
        }
    }
}
