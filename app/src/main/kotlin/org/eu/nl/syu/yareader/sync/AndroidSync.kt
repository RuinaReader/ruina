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

package org.eu.nl.syu.yareader.sync

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.provider.Settings
import java.io.File
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DatabaseStartupResult
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.library.SyncFolder
import org.eu.nl.syu.yareader.library.bookStorage
import org.eu.nl.syu.yareader.library.decryptedSources
import org.eu.nl.syu.yareader.library.uri
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.direct.AndroidDirect

/** @param onRemoved tells the screens to forget what they keep about books that another device has removed */
class AndroidSync(private val app: Context, private val onRemoved: suspend (LibraryAccess, Collection<BookInfo>) -> Unit) : SyncPlatform {

    override val memoryFile get() = File(app.noBackupFilesDir, "devicesync/memory.json")

    override val defaultName: String
        get() = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME) else null)
            ?.trim()?.ifEmpty { null } ?: Build.MODEL

    override val storage get() = app.bookStorage
    override val sources get() = decryptedSources(app)

    override val direct = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) AndroidDirect(app) else null

    override val kind get() = if (app.resources.configuration.smallestScreenWidthDp >= 600) "tablet" else "phone"

    override val icon get() = app.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(PropNames.App.APP_ICON, null)?.ifEmpty { null }

    override fun openStore(): SyncStore? = SyncFolder.uri(app)?.let { openSyncStore(app, it) }

    override fun connect(): SyncPlatform.Connection {
        val database = DBServiceAccessor(app as? ContextWrapper ?: ContextWrapper(app))
        return object : SyncPlatform.Connection, LibraryAccess by database {
            override suspend fun awaitReady() = database.awaitDatabaseReady() is DatabaseStartupResult.Ready
            override fun close() = database.unbind()
        }
    }

    override suspend fun onBooksRemoved(library: LibraryAccess, books: Collection<BookInfo>) = onRemoved(library, books)
}
