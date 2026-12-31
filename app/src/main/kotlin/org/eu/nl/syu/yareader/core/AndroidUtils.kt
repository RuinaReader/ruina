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
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.Html
import android.os.Build
import android.os.Environment
import android.view.WindowManager
import java.io.File
import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.reader.PageBackgrounds
import org.eu.nl.syu.yareader.settings.SettingsManager

/** The pictures that can lie behind the text of a book. */
val Context.pageBackgrounds: PageBackgrounds get() = PageBackgrounds(File(filesDir, "backgrounds"), AssetResources(this))

/** What [Utils] needs Android for. */
object AndroidUtils {

    fun sanitizeHtmlText(value: String?): String? = htmlToPlainText(value, ::textOfHtml)

    fun textOfHtml(html: String): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString()
        } else {
            @Suppress("DEPRECATION") // deprecated in api 24 but minapi is 23 so...
            Html.fromHtml(html).toString()
        }

    fun retrieveAndUseDPI(activity: Activity) {
        val resources = activity.applicationContext.resources
        // As in browsers, a pixel of a book is one dp
        Utils.useDpi(resources.configuration.densityDpi, ofBooks = (resources.displayMetrics.density * 96).roundToInt())
    }

    fun getScreenOrientation(activity: Activity): Int {
        activity.window?.let {
            return it.attributes.screenOrientation
        }
        return ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    fun screenOrientationCode(value: String?): Int {
        val ordinal = value?.toIntOrNull()
        val orientation = ordinal?.let { runCatching { SettingsManager.ScreenOrientation.byOrdinal(it) }.getOrNull() }
            ?: SettingsManager.ScreenOrientation.SYSTEM_SENSOR
        return orientation.code
    }

    /** Converts a saved brightness percent (0..100, or -1 for system default) to [WindowManager.LayoutParams.screenBrightness]. */
    fun windowBrightnessOf(percent: Int): Float =
        if (percent < 0) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        else (percent.coerceIn(0, 100) / 100f).coerceAtLeast(0.01f)

    /** Converts [WindowManager.LayoutParams.screenBrightness] back to 0..100, or -1 for system default. */
    fun brightnessPercentOf(windowBrightness: Float): Int =
        if (windowBrightness < 0f) -1 else (windowBrightness.coerceIn(0f, 1f) * 100f).roundToInt()

    /** Duration to keep the screen awake while reading; null lets the system decide, [Long.MAX_VALUE] keeps it on. */
    fun keepScreenOnTimeoutMs(value: String?): Long? {
        val minutes = value?.toIntOrNull() ?: return null
        return when {
            minutes == -1 -> Long.MAX_VALUE
            minutes in 1..5 -> minutes * 60_000L
            else -> null
        }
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
}
