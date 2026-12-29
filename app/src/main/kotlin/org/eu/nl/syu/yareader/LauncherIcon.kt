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

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.DrawableRes
import org.eu.nl.syu.yareader.core.SRLog

// The icons on the home screen. Each has an activity-alias in the manifest, and only that of the chosen one is enabled

private val log = SRLog.create("appicon")

// Of the code, which is not that of the variant that is installed
private const val PACKAGE = "org.eu.nl.syu.yareader"

/** Once released it must never change. */
internal val AppIcon.alias: String
    get() = when (this) {
        AppIcon.MIDNIGHT -> "StartupActivity"
        AppIcon.ONYX -> "icon.Onyx"
        AppIcon.HARBOUR -> "icon.Harbour"
        AppIcon.FOREST -> "icon.Forest"
        AppIcon.CRIMSON -> "icon.Crimson"
        AppIcon.PLUM -> "icon.Plum"
        AppIcon.WALNUT -> "icon.Walnut"
        AppIcon.RUST -> "icon.Rust"
        AppIcon.OCHRE -> "icon.Ochre"
        AppIcon.LINEN -> "icon.Linen"
        AppIcon.RAINBOW -> "icon.Rainbow"
        AppIcon.TRANS -> "icon.Trans"
        AppIcon.NONBINARY -> "icon.Nonbinary"
        AppIcon.LESBIAN -> "icon.Lesbian"
        AppIcon.GAY_MEN -> "icon.GayMen"
        AppIcon.BI -> "icon.Bi"
        AppIcon.PAN -> "icon.Pan"
        AppIcon.ACE -> "icon.Ace"
    }

@get:DrawableRes
val AppIcon.launcherIcon: Int
    get() = when (this) {
        AppIcon.MIDNIGHT -> R.mipmap.app_icon_midnight
        AppIcon.ONYX -> R.mipmap.app_icon_onyx
        AppIcon.HARBOUR -> R.mipmap.app_icon_harbour
        AppIcon.FOREST -> R.mipmap.app_icon_forest
        AppIcon.CRIMSON -> R.mipmap.app_icon_crimson
        AppIcon.PLUM -> R.mipmap.app_icon_plum
        AppIcon.WALNUT -> R.mipmap.app_icon_walnut
        AppIcon.RUST -> R.mipmap.app_icon_rust
        AppIcon.OCHRE -> R.mipmap.app_icon_ochre
        AppIcon.LINEN -> R.mipmap.app_icon_linen
        AppIcon.RAINBOW -> R.mipmap.app_icon_rainbow
        AppIcon.TRANS -> R.mipmap.app_icon_trans
        AppIcon.NONBINARY -> R.mipmap.app_icon_nonbinary
        AppIcon.LESBIAN -> R.mipmap.app_icon_lesbian
        AppIcon.GAY_MEN -> R.mipmap.app_icon_gay_men
        AppIcon.BI -> R.mipmap.app_icon_bi
        AppIcon.PAN -> R.mipmap.app_icon_pan
        AppIcon.ACE -> R.mipmap.app_icon_ace
    }

private fun AppIcon.component(context: Context) = ComponentName(context.packageName, "$PACKAGE.$alias")

/** Puts this icon on the home screen, if another one is there. Closes the app if it was opened with that one. */
fun AppIcon.showOnHomeScreen(context: Context) {
    val packages = context.packageManager
    // The chosen one first. The app is never without an icon in between
    val changes = (listOf(this) + (AppIcon.entries - this)).mapNotNull { icon ->
        val state = when {
            icon == this && icon == AppIcon.DEFAULT -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            icon == this -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            icon == AppIcon.DEFAULT -> PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            else -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        }
        val component = icon.component(context)
        if (packages.getComponentEnabledSetting(component) == state) null else component to state
    }
    if (changes.isEmpty()) return
    log.info("The icon is now $code")
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        packages.setComponentEnabledSettings(
            changes.map { (component, state) -> PackageManager.ComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP) }
        )
    } else {
        for ((component, state) in changes) packages.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
    }
}
