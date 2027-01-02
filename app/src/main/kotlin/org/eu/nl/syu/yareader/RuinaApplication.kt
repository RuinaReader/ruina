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

package org.eu.nl.syu.yareader

import android.app.Application
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.core.AndroidLogging
import org.eu.nl.syu.yareader.core.AppInfo
import org.eu.nl.syu.yareader.core.LooperTaskQueue
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.engine.activeReaderEngine
import org.eu.nl.syu.yareader.sync.AndroidSync
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.ui.PictureMemory
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewCache
import org.eu.nl.syu.yareader.ui.screens.startup.LastBookSnapshot
import org.eu.nl.syu.yareader.ui.textOf

/** Runs before every activity and service, and gives the shared code its Android parts. */
class RuinaApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        AppInfo.current = AppInfo(isDebug = BuildConfig.DEBUG)
        AndroidLogging.install(this)
        LooperTaskQueue.install()
        // Must stay cheap: this only names the engine. Its library is loaded later, on the engine's thread
        ReaderEngines.active = activeReaderEngine
        GenresCollection.setLanguage(textOf(Res.string.genre_names_language))
        AppServices.current = AndroidServices(this)
        DeviceSync.current = DeviceSync(AndroidSync(this) { library, books ->
            LastBookSnapshot.forget(this, books)
            books.forEach { BookOverviewCache.forget(library, it) }
        })
    }

    /** Who needs less memory in the background is closed later, and is there at once when the user comes back. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) PictureMemory.clear()
    }
}
