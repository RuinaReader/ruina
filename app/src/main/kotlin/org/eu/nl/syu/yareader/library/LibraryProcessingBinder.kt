/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

package org.eu.nl.syu.yareader.library

import android.net.Uri
import android.os.Binder
import org.eu.nl.syu.yareader.core.TaskQueue

/**
 * Class used for the client Binder.  Because we know this service always
 * runs in the same process as its clients, we don't need to deal with IPC.
 *
 * Most of the functions in this class use callbacks to return a result.
 * We use the caller's thread handle for this, so the callback is executed on the caller's thread.
 */
class LibraryProcessingBinder(val service: LibraryProcessingService) : Binder() {

    enum class AppStorageType {
        AppLibrary,
        AppFonts
    }

    val progress: ImportProgress get() = service.progress

    fun copyFolder(folderUri: Uri) {
        service.copyFolder(folderUri)
    }

    fun copyFile(fileUri: Uri) {
        service.copyFile(fileUri)
    }

    fun indexFolder(folderPath: String) {
        service.indexFolder(folderPath)
    }

    /**
     * Add the books from the sync folder to the library.
     * @param forceImport read again the books that are already in the library
     */
    fun syncFolder(treeUri: Uri, forceImport: Boolean = false) {
        service.syncFolder(treeUri, forceImport)
    }

    fun importFonts(folderUri: Uri) {
        service.importFonts(folderUri)
    }

    /** @param onResult gets the names of the files, on the [queue] */
    fun enumAppStorage(storageType: AppStorageType, queue: TaskQueue, onResult: (Collection<String>) -> Unit) {
        service.enumAppStorage(storageType, queue, onResult)
    }

    fun registerProgressCallback(callback: ImportObserver, queue: TaskQueue) {
        service.progress.observe(callback, queue)
    }

    fun unregisterProgressCallback() {
        service.progress.stopObserving()
    }

    fun requestStop() {
        service.progress.requestStop()
    }

    fun isBusy(): Boolean = service.progress.isBusy

    fun getProcessStatus(): ImportStatus = service.progress.status
}
