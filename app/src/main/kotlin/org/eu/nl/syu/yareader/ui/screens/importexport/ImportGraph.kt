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

package org.eu.nl.syu.yareader.ui.screens.importexport

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import java.io.File
import org.eu.nl.syu.yareader.MainActivity
import org.eu.nl.syu.yareader.helpers.StorageEnumerator
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.ui.AppScreens
import org.eu.nl.syu.yareader.ui.screens.library.DeviceFolders
import org.eu.nl.syu.yareader.ui.screens.library.FolderViewScreen
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel

/** Where books come from. */
fun NavGraphBuilder.importGraph(app: AppScreens, settingsModel: SettingsViewModel) {
    composable(LibraryRoutes.Import) {
        ImportScreen(
            activity = LocalActivity.current as FragmentActivity,
            settingsViewModel = settingsModel,
            showIncognitoStrip = app.hasStatusStrip,
            onBack = app::back,
            onLibraryRefresh = { app.library.requestLibraryRefresh() }
        )
    }

    composable(LibraryRoutes.Browse) {
        Surface(modifier = Modifier.fillMaxSize()) {
            FolderViewScreen(StorageFolders(LocalContext.current), showIncognitoStrip = app.hasStatusStrip, onBack = app::back)
        }
    }
}

/** The storages of the phone: its own, and cards. */
private class StorageFolders(private val context: Context) : DeviceFolders {
    override val roots get() = StorageEnumerator.storageEntries.map { DeviceFolders.Root(it.label, it.path) }

    override fun open(book: File) = context.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.fromFile(book), context, MainActivity::class.java).setPackage(context.packageName)
    )
}
