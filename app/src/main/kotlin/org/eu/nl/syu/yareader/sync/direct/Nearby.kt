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

package org.eu.nl.syu.yareader.sync.direct

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import org.eu.nl.syu.yareader.core.SRLog
import java.io.Closeable
import java.net.Inet6Address

/**
 * Makes this device visible to others in the same network, and looks for them, without any server.
 *
 * @param onFound the beginning of the key of a device, and its address.
 */
@Suppress("DEPRECATION")
internal class Nearby(context: Context, key: String, port: Int, private val onFound: (String, String) -> Unit) : Closeable {
    private val log = SRLog.create("nearby")
    private val manager = context.getSystemService(NsdManager::class.java)
    private val ownName = PREFIX + key.take(KEY_LENGTH)

    // Without it Android doesn't pass on what is meant for all devices in the network
    private val lock = context.applicationContext.getSystemService(WifiManager::class.java)?.createMulticastLock("ruina-nearby")?.apply { setReferenceCounted(false) }
    private val waiting = ArrayDeque<NsdServiceInfo>()
    private var isResolving = false
    private var isClosed = false

    private val registration = object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) = Unit
        override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) {
            log.warn("not visible in this network: $error")
        }
        override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
        override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
    }

    private val discovery = object : NsdManager.DiscoveryListener {
        override fun onServiceFound(info: NsdServiceInfo) {
            if (!info.serviceName.startsWith(PREFIX) || info.serviceName.startsWith(ownName)) return
            synchronized(waiting) { waiting.addLast(info) }
            resolveNext()
        }

        override fun onServiceLost(info: NsdServiceInfo) = Unit
        override fun onDiscoveryStarted(type: String) = Unit
        override fun onDiscoveryStopped(type: String) = Unit
        override fun onStartDiscoveryFailed(type: String, error: Int) {
            log.warn("can't look for others in this network: $error")
        }
        override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
    }

    init {
        runCatching { lock?.acquire() }
        val info = NsdServiceInfo().apply {
            serviceName = ownName
            serviceType = TYPE
            setPort(port)
        }
        attempt { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration) }
        attempt { manager.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, discovery) }
    }

    /** Older versions of Android can only do one at a time. */
    private fun resolveNext() {
        val next = synchronized(waiting) {
            if (isResolving || isClosed) return
            waiting.removeFirstOrNull()?.also { isResolving = true } ?: return
        }
        fun done() {
            synchronized(waiting) { isResolving = false }
            resolveNext()
        }
        attempt {
            manager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onServiceResolved(info: NsdServiceInfo) {
                    val host = info.host
                    // An IPv6 address that is only valid on one cable or antenna can't be handed on
                    if (host != null && !(host is Inet6Address && host.isLinkLocalAddress)) {
                        val address = host.hostAddress.orEmpty().substringBefore('%')
                        onFound(info.serviceName.removePrefix(PREFIX).take(KEY_LENGTH), if (host is Inet6Address) "[$address]:${info.port}" else "$address:${info.port}")
                    }
                    done()
                }

                override fun onResolveFailed(info: NsdServiceInfo, error: Int) = done()
            })
        }
    }

    private fun attempt(block: () -> Unit) {
        try {
            block()
        } catch (e: RuntimeException) {
            log.warn("the search in this network has failed: $e")
        }
    }

    override fun close() {
        synchronized(waiting) { isClosed = true }
        attempt { manager.unregisterService(registration) }
        attempt { manager.stopServiceDiscovery(discovery) }
        runCatching { lock?.release() }
    }

    companion object {
        const val KEY_LENGTH = 16
        private const val PREFIX = "ruina-"
        private const val TYPE = "_ruina._udp"
    }
}
