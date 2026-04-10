/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 * Modified by YAReader Contributors.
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

package org.eu.nl.syu.yareader.helpers

import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.BookmarkEditActionsListener
import org.eu.nl.syu.yareader.settings.SRProperties

interface ActivityControl {
    fun onUserActivity()
    fun isFullScreen(): Boolean
    fun setFullscreen(value: Boolean)
    fun setSetting(name: String, value: Any, notify: Boolean)
    fun setSettings(props: SRProperties, notify: Boolean)
    fun isIncognitoMode(): Boolean
    fun getScreenBacklightLevel(): Int
    fun setScreenBacklightLevel(backlight: Int)
    fun showToast(message: String)
    fun showToast(resId: Int)
    fun showToast(resId: Int, vararg formatArgs: Any?)
    fun showBookInfo(bookInfo: BookInfo)
    fun copyBookQuote(bookInfo: BookInfo, quote: String)
    fun shareBookQuote(bookInfo: BookInfo, quote: String)
    fun openDefinitionLookup(text: String)
    fun showBookmarkEditFragment(
        bookmark: Bookmark,
        isNew: Boolean,
        actionsListener: BookmarkEditActionsListener
    )

    fun saveDataToFile(bookInfo: BookInfo, data: ByteArray): BookInfo?
    fun lockOrientation()
    fun unlockOrientation()
    fun openSettings(fragmentClassName: String? = null)
    fun openAboutDialog()
    fun openLibrary(pageNo: Int)
    fun openFileSelector()
    fun openExternalDictionary(text: String)
    fun requestPostNotificationPermissions()
    fun openURL(url: String, confirmation: Boolean)
    fun openSearchFragment(bookInfo: BookInfo)
    fun exitReader()

    fun openBookmarks(bookInfo: BookInfo): Boolean

    fun openReaderMenu(): Boolean

    fun openStylePanel(): Boolean

    fun openTOCPanel(): Boolean

    fun openGoPanel(): Boolean

    fun openTTSPanel(): Boolean

    fun showImageViewerControls(
        onZoomIn: () -> Unit,
        onZoom100: () -> Unit,
        onZoomFit: () -> Unit,
        onZoomOut: () -> Unit,
        onSave: () -> Unit,
        onClose: () -> Unit
    )

    fun hideImageViewerControls()

    fun showProgress(taskName: String, progress: Int, isIndeterminate: Boolean, filePath: String = "", title: String? = null, authors: String? = null, format: String? = null)

    fun hideProgress()
}
