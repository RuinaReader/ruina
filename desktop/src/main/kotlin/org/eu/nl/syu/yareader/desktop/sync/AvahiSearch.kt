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

package org.eu.nl.syu.yareader.desktop.sync

import java.io.Closeable
import kotlin.concurrent.thread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.sync.direct.Nearby
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.Tuple
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.Position
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.exceptions.DBusException
import org.freedesktop.dbus.exceptions.DBusExecutionException
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt16
import org.freedesktop.dbus.types.UInt32

/**
 * Makes this computer visible to others in the same network, and looks for them, with the service that most systems
 * have for that.
 *
 * @param onFound the beginning of the key of a device, and its address.
 */
class AvahiSearch(private val bus: DBusConnection, key: String, port: Int, private val onFound: (String, String) -> Unit) : Closeable {
    private val ownName = Nearby.nameOf(key)
    private val server: AvahiServer? = attempt { bus.getRemoteObject(SERVICE, "/", AvahiServer::class.java) }
    private var group: AvahiEntryGroup? = null
    private var browser: AvahiServiceBrowser? = null
    private val listener: AutoCloseable?

    @Volatile
    private var isClosed = false

    init {
        // Before the search begins: what is known already is reported at once
        listener = attempt { bus.addSigHandler(AvahiServiceBrowser.ItemNew::class.java, ::use) }
        attempt {
            group = server?.EntryGroupNew()?.let { bus.getRemoteObject(SERVICE, it.path, AvahiEntryGroup::class.java) }?.apply {
                AddService(ANY, ANY, UInt32(0), ownName, Nearby.SERVICE, "", "", UInt16(port), emptyList())
                Commit()
            }
        }
        attempt { browser = server?.ServiceBrowserNew(ANY, ANY, Nearby.SERVICE, "", UInt32(0))?.let { bus.getRemoteObject(SERVICE, it.path, AvahiServiceBrowser::class.java) } }
    }

    private fun use(item: AvahiServiceBrowser.ItemNew) {
        if (item.type != Nearby.SERVICE || item.label.startsWith(ownName)) return
        val key = Nearby.keyIn(item.label) ?: return
        // A device that has just gone takes seconds to be missed, and the others needn't wait for that
        thread(name = "nearby", isDaemon = true) { attempt { resolve(item, key) } }
    }

    private fun resolve(item: AvahiServiceBrowser.ItemNew, key: String) {
        val found = server?.ResolveService(item.network, item.protocol, item.label, item.type, item.domain, IPV4, UInt32(0)) ?: return
        if (!isClosed) onFound(key, "${found.address}:${found.port}")
    }

    private fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (e: DBusException) {
        warn(e)
    } catch (e: DBusExecutionException) {
        warn(e)
    }

    private fun warn(e: Exception): Nothing? {
        if (!isClosed) log.warn("the search in this network has failed: $e")
        return null
    }

    override fun close() {
        isClosed = true
        attempt { listener?.close() }
        attempt { group?.Free() }
        attempt { browser?.Free() }
    }

    private companion object {
        val log = SRLog.create("nearby")
        const val SERVICE = "org.freedesktop.Avahi"
        const val ANY = -1
        const val IPV4 = 0
    }
}

/** These are public, because the library uses them by reflection. */
@DBusInterfaceName("org.freedesktop.Avahi.Server")
interface AvahiServer : DBusInterface {
    fun EntryGroupNew(): DBusPath
    fun ServiceBrowserNew(network: Int, protocol: Int, type: String, domain: String, flags: UInt32): DBusPath
    fun ResolveService(network: Int, protocol: Int, name: String, type: String, domain: String, addressProtocol: Int, flags: UInt32): AvahiService
}

class AvahiService(
    @field:Position(0) val network: Int,
    @field:Position(1) val protocol: Int,
    @field:Position(2) val name: String,
    @field:Position(3) val type: String,
    @field:Position(4) val domain: String,
    @field:Position(5) val host: String,
    @field:Position(6) val addressProtocol: Int,
    @field:Position(7) val address: String,
    @field:Position(8) val port: UInt16,
    @field:Position(9) val texts: List<List<Byte>>,
    @field:Position(10) val flags: UInt32
) : Tuple()

@DBusInterfaceName("org.freedesktop.Avahi.EntryGroup")
interface AvahiEntryGroup : DBusInterface {
    fun AddService(network: Int, protocol: Int, flags: UInt32, name: String, type: String, domain: String, host: String, port: UInt16, texts: List<List<Byte>>)
    fun Commit()
    fun Free()
}

@DBusInterfaceName("org.freedesktop.Avahi.ServiceBrowser")
interface AvahiServiceBrowser : DBusInterface {
    fun Free()

    class ItemNew(path: String, val network: Int, val protocol: Int, val label: String, val type: String, val domain: String, val flags: UInt32) :
        DBusSignal(path, network, protocol, label, type, domain, flags)
}
