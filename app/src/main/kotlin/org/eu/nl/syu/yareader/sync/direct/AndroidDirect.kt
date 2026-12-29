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
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.Closeable
import java.io.File
import org.eu.nl.syu.yareader.library.bookStorage
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.BookMode

/** iroh needs Android 7, and what is used here Android 8. */
@RequiresApi(Build.VERSION_CODES.O)
class AndroidDirect(private val app: Context) : DirectPlatform {
    private val networks get() = app.getSystemService(ConnectivityManager::class.java)

    override val folder get() = File(app.noBackupFilesDir, "devicesync")
    override val storage get() = app.bookStorage
    override val bookMode get() = BookMode.of(app.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(PropNames.App.SYNC_BOOKS, null))
    override val isMetered get() = networks.isActiveNetworkMetered

    override fun lookNearby(key: String, port: Int, onFound: (key: String, address: String) -> Unit): Closeable = AndroidNearby(app, key, port, onFound)

    override fun watchNetwork(onChange: () -> Unit): Closeable {
        val watcher = object : ConnectivityManager.NetworkCallback() {
            private var isFree: Boolean? = null

            override fun onAvailable(network: Network) = onChange()

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                val isFreeNow = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                if (isFreeNow != isFree) onChange()
                isFree = isFreeNow
            }
        }
        networks.registerDefaultNetworkCallback(watcher)
        return Closeable { networks.unregisterNetworkCallback(watcher) }
    }
}
