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

package org.eu.nl.syu.yareader.desktop.sync

import java.io.Closeable
import java.io.File
import java.net.NetworkInterface
import java.net.SocketException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.concurrent.thread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.BookMode
import org.eu.nl.syu.yareader.sync.direct.DirectPlatform
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.exceptions.DBusException
import org.freedesktop.dbus.exceptions.DBusExecutionException
import org.freedesktop.dbus.interfaces.Properties

/** What the direct connection needs from Linux. Without Avahi or NetworkManager it still works, but knows less. */
class DesktopDirect(override val folder: File, override val storage: BookStorage, private val settings: KeyValueStore) : DirectPlatform {
    init {
        // The keys of the devices are in there
        if (!folder.mkdirs() && !folder.isDirectory) log.error("'$folder' can't be made")
        Files.setPosixFilePermissions(folder.toPath(), PosixFilePermissions.fromString("rwx------"))
    }

    /** Where Avahi and NetworkManager are found. */
    private val bus: DBusConnection? by lazy {
        try {
            DBusConnectionBuilder.forSystemBus().withShared(false).build()
        } catch (e: DBusException) {
            log.warn("the bus of the system can't be used: $e")
            null
        }
    }

    override val bookMode get() = BookMode.of(settings.getString(PropNames.App.SYNC_BOOKS))

    override val isMetered: Boolean
        get() = try {
            val manager = bus?.getRemoteObject("org.freedesktop.NetworkManager", "/org/freedesktop/NetworkManager", Properties::class.java)
            // 1 is yes, and 3 is probably
            manager?.Get<Number>("org.freedesktop.NetworkManager", "Metered")?.toInt() in listOf(1, 3)
        } catch (_: DBusException) {
            false
        } catch (_: DBusExecutionException) {
            false
        }

    override fun lookNearby(key: String, port: Int, onFound: (key: String, address: String) -> Unit): Closeable =
        bus?.let { AvahiSearch(it, key, port, onFound) } ?: Closeable { }

    /** Not every computer has something that would tell, so it looks from time to time. */
    override fun watchNetwork(onChange: () -> Unit): Closeable {
        val watcher = thread(name = "network", isDaemon = true) {
            var known = network()
            try {
                while (true) {
                    Thread.sleep(LOOK_INTERVAL_MS)
                    val now = network()
                    if (now != known) onChange()
                    known = now
                }
            } catch (_: InterruptedException) {
                // Closed
            }
        }
        return Closeable { watcher.interrupt() }
    }

    private fun network(): Pair<Set<String>, Boolean> = addresses() to isMetered

    private fun addresses(): Set<String> = try {
        NetworkInterface.networkInterfaces().filter { it.isUp && !it.isLoopback }.flatMap { it.inetAddresses() }.map { it.hostAddress }.toList().toSet()
    } catch (_: SocketException) {
        emptySet()
    }

    private companion object {
        val log = SRLog.create("direct")
        const val LOOK_INTERVAL_MS = 10_000L
    }
}
