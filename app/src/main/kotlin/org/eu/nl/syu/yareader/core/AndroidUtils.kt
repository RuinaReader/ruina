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

package org.eu.nl.syu.yareader.core

import android.Manifest
import android.app.Activity
import android.content.ContentResolver
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.Html
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.view.WindowManager
import androidx.documentfile.provider.DocumentFile
import java.io.File
import org.eu.nl.syu.yareader.settings.SettingsManager

/** What [Utils] needs Android for. */
object AndroidUtils {

    private val log = SRLog.create("utils")

    private val HTML_MARKUP_REGEX = Regex("(<[^>]+>|&(?:#\\d+|#x[0-9a-fA-F]+|[A-Za-z]+);)")

    fun sanitizeHtmlText(value: String?): String? {
        val candidate = value?.trim().orEmpty()
        if (candidate.isBlank()) return null

        val normalizedSeparators = candidate
            .replace('\u2028', '\n')
            .replace('\u2029', '\n')

        val decoded = if (HTML_MARKUP_REGEX.containsMatchIn(normalizedSeparators)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                Html.fromHtml(normalizedSeparators, Html.FROM_HTML_MODE_LEGACY).toString()
            } else {
                @Suppress("DEPRECATION") // deprecated in api 24 but minapi is 23 so...
                Html.fromHtml(normalizedSeparators).toString()
            }
        } else {
            normalizedSeparators
        }

        return decoded
            .replace('\u00A0', ' ')
            .replace('\r', '\n')
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
            .ifBlank { null }
    }

    fun retrieveAndUseDPI(activity: Activity) {
        Utils.useDpi(activity.resources.configuration.densityDpi)
    }

    fun readFromDocFile(contentResolver: ContentResolver, docFile: DocumentFile): ByteArray? {
        return readFromUri(contentResolver, docFile.uri, docFile.length().toInt())
    }

    fun readFromUri(contentResolver: ContentResolver, fileUri: Uri, size: Int = -1): ByteArray? {
        var binaryData: ByteArray? = null
        try {
            val inputStream = contentResolver.openInputStream(fileUri)
                ?: throw RuntimeException("Failed to create input stream")
            binaryData = Utils.readFromStream(inputStream, size)
            inputStream.close()
        } catch (e: Exception) {
            log.error("Cannot read data from Uri \"$fileUri\": $e")
        }
        return binaryData
    }

    fun calcSHA256(contentResolver: ContentResolver, docFile: DocumentFile): String {
        return calcSHA256(contentResolver, docFile.uri)
    }

    fun calcSHA256(contentResolver: ContentResolver, fileUri: Uri): String {
        try {
            val inputStream = contentResolver.openInputStream(fileUri)
                ?: throw RuntimeException("Failed to create input stream")
            val hash = Utils.calcSHA256(inputStream)
            inputStream.close()
            return hash
        } catch (e: Exception) {
            log.error("Cannot read data from Uri \"$fileUri\": $e")
        }
        return ""
    }

    fun getNativeFile(docFile: DocumentFile, checkPresence: Boolean = true): File? {
        return getNativeFile(docFile.uri, checkPresence)
    }

    fun getNativeFile(uri: Uri, checkPresence: Boolean = true): File? {
        if (uri.scheme == "file") {
            uri.path?.let {
                val file = File(it)
                if (checkPresence && (!file.exists() || !file.canRead()))
                    return null
                return file
            }
        }
        return null
    }

    fun readRawResource(context: Context, resId: Int): ByteArray? {
        var data: ByteArray? = null
        try {
            val inputStream = context.resources.openRawResource(resId)
            data = Utils.readFromStream(inputStream)
            inputStream.close()
        } catch (e: Exception) {
            log.error("Failed to open resource $resId")
        }
        return data
    }

    fun getAvailableTextures(context: Context): Array<SettingsManager.PageBackgroundInfo> {
        val list = ArrayList<SettingsManager.PageBackgroundInfo>()
        //list.add(SettingsManager.BACKGROUND_NONE)
        list.addAll(SettingsManager.INTERNAL_BACKGROUNDS)
        list.addAll(findExtraTextures(context))
        return list.toTypedArray()
    }

    private fun findExtraTextures(context: Context): Collection<SettingsManager.PageBackgroundInfo> {
        val resList = ArrayList<SettingsManager.PageBackgroundInfo>()
        val filesDir = context.filesDir
        val extraBackgrounds = File(filesDir, "backgrounds")
        if (extraBackgrounds.exists()) {
            val filesList = extraBackgrounds.listFiles()
            if (null != filesList) {
                for (f in filesList) {
                    if (f.isFile && f.exists()) {
                        val name = f.name
                        val lcName = name.lowercase()
                        if (lcName.endsWith(".png") ||
                            lcName.endsWith(".jpg") ||
                            lcName.endsWith(".jpeg") ||
                            lcName.endsWith(".gif")
                        ) {
                            val itemName = name.substring(0, name.lastIndexOf('.'))
                            var tiled = false
                            if (itemName.indexOf("tiled") != -1)
                                tiled = true
                            val item = SettingsManager.PageBackgroundInfo(
                                id = f.absolutePath,
                                name = itemName,
                                tiled = tiled,
                                filePath = f.absolutePath
                            )
                            resList.add(item)
                        }
                    }
                }
            }
        }
        return resList
    }

    fun getScreenOrientation(activity: Activity): Int {
        activity.window?.let {
            return it.attributes.screenOrientation
        }
        return ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    fun applyScreenOrientation(activity: Activity, screenOrientation: Int) {
        activity.requestedOrientation = screenOrientation
        val wnd = activity.window
        if (wnd != null) {
            val attrs: WindowManager.LayoutParams = wnd.attributes
            attrs.screenOrientation = screenOrientation
            wnd.attributes = attrs
        }
    }

    fun checkStoragePermissions(context: Context): Boolean {
        // Check permission for external/shared storage
        val res: Boolean
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // API 23 (Android 6.0) - API 29 (Android 10)
            val readExtStoragePermissionCheck =
                context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
            val writeExtStoragePermissionCheck =
                context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            res = (PackageManager.PERMISSION_GRANTED == readExtStoragePermissionCheck) &&
                    (PackageManager.PERMISSION_GRANTED == writeExtStoragePermissionCheck)
        } else {
            // API 30+ (Android 11+)
            res = Environment.isExternalStorageManager()
        }
        return res
    }

    fun checkPostNotificationPermissions(context: Context): Boolean {
        // Check permission to post notification
        val res: Boolean
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            // before API 33 (before Android 13)
            // already allowed after application installation
            res = true
        } else {
            val postNotificationsPermissionCheck =
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            // API 33+ (Android 13+)
            res = PackageManager.PERMISSION_GRANTED == postNotificationsPermissionCheck
        }
        return res
    }

    fun scanDrawableForVisibleArea(drawable: Drawable): Rect {
        val w = drawable.intrinsicWidth
        val h = drawable.intrinsicHeight
        val area = Rect(w, h, 0, 0)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val backupBounds = drawable.bounds
        drawable.bounds = Rect(0, 0, w, h)
        drawable.draw(canvas)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val color = bitmap.getPixel(x, y)
                if (Color.alpha(color) != 0) {
                    area.union(x, y)
                }
            }
        }
        drawable.bounds = backupBounds
        return area
    }

    fun getPseudoFilePath(docFile: DocumentFile): String? {
        // https://developer.android.com/reference/androidx/documentfile/provider/DocumentFile#getParentFile()
        // The underlying android.provider.DocumentsProvider only defines a forward mapping
        // from parent to child, so the reverse mapping of child to parent offered here is
        // purely a convenience method, and it may be incorrect if the underlying tree structure changes.
        val name = docFile.name
        docFile.parentFile?.let { return getPseudoFilePath(it) + File.separator + name }
        return name
    }
}
