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

package org.eu.nl.syu.yareader

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.runtime.staticCompositionLocalOf
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.StringResource

/**
 * The icons of the app to choose from. Each has an activity-alias in the manifest, and only that of the chosen one is
 * enabled. The files of an icon are made by `icons_src/ruina/make.py`.
 *
 * @property ink the color of the line under the pages, which can be read on the background.
 * @property banner the paths of its banner, see RuinaBanner.
 */
enum class AppIcon(
    val code: String,
    internal val alias: String,
    val title: StringResource,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val mark: Int,
    @param:ColorRes val background: Int,
    @param:ColorRes val ink: Int,
    @param:RawRes val banner: Int
) {
    MIDNIGHT("midnight", "StartupActivity", Res.string.app_icon_midnight, R.mipmap.app_icon_midnight, R.drawable.app_icon_midnight_foreground, R.color.app_icon_midnight_background, R.color.app_icon_midnight_ink, R.raw.app_icon_midnight_banner),
    ONYX("onyx", "icon.Onyx", Res.string.app_icon_onyx, R.mipmap.app_icon_onyx, R.drawable.app_icon_onyx_foreground, R.color.app_icon_onyx_background, R.color.app_icon_onyx_ink, R.raw.app_icon_onyx_banner),
    HARBOUR("harbour", "icon.Harbour", Res.string.app_icon_harbour, R.mipmap.app_icon_harbour, R.drawable.app_icon_harbour_foreground, R.color.app_icon_harbour_background, R.color.app_icon_harbour_ink, R.raw.app_icon_harbour_banner),
    FOREST("forest", "icon.Forest", Res.string.app_icon_forest, R.mipmap.app_icon_forest, R.drawable.app_icon_forest_foreground, R.color.app_icon_forest_background, R.color.app_icon_forest_ink, R.raw.app_icon_forest_banner),
    CRIMSON("crimson", "icon.Crimson", Res.string.app_icon_crimson, R.mipmap.app_icon_crimson, R.drawable.app_icon_crimson_foreground, R.color.app_icon_crimson_background, R.color.app_icon_crimson_ink, R.raw.app_icon_crimson_banner),
    PLUM("plum", "icon.Plum", Res.string.app_icon_plum, R.mipmap.app_icon_plum, R.drawable.app_icon_plum_foreground, R.color.app_icon_plum_background, R.color.app_icon_plum_ink, R.raw.app_icon_plum_banner),
    WALNUT("walnut", "icon.Walnut", Res.string.app_icon_walnut, R.mipmap.app_icon_walnut, R.drawable.app_icon_walnut_foreground, R.color.app_icon_walnut_background, R.color.app_icon_walnut_ink, R.raw.app_icon_walnut_banner),
    RUST("rust", "icon.Rust", Res.string.app_icon_rust, R.mipmap.app_icon_rust, R.drawable.app_icon_rust_foreground, R.color.app_icon_rust_background, R.color.app_icon_rust_ink, R.raw.app_icon_rust_banner),
    OCHRE("ochre", "icon.Ochre", Res.string.app_icon_ochre, R.mipmap.app_icon_ochre, R.drawable.app_icon_ochre_foreground, R.color.app_icon_ochre_background, R.color.app_icon_ochre_ink, R.raw.app_icon_ochre_banner),
    LINEN("linen", "icon.Linen", Res.string.app_icon_linen, R.mipmap.app_icon_linen, R.drawable.app_icon_linen_foreground, R.color.app_icon_linen_background, R.color.app_icon_linen_ink, R.raw.app_icon_linen_banner),

    RAINBOW("rainbow", "icon.Rainbow", Res.string.app_icon_rainbow, R.mipmap.app_icon_rainbow, R.drawable.app_icon_rainbow_foreground, R.color.app_icon_rainbow_background, R.color.app_icon_rainbow_ink, R.raw.app_icon_rainbow_banner),
    TRANS("trans", "icon.Trans", Res.string.app_icon_trans, R.mipmap.app_icon_trans, R.drawable.app_icon_trans_foreground, R.color.app_icon_trans_background, R.color.app_icon_trans_ink, R.raw.app_icon_trans_banner),
    NONBINARY("nonbinary", "icon.Nonbinary", Res.string.app_icon_nonbinary, R.mipmap.app_icon_nonbinary, R.drawable.app_icon_nonbinary_foreground, R.color.app_icon_nonbinary_background, R.color.app_icon_nonbinary_ink, R.raw.app_icon_nonbinary_banner),
    LESBIAN("lesbian", "icon.Lesbian", Res.string.app_icon_lesbian, R.mipmap.app_icon_lesbian, R.drawable.app_icon_lesbian_foreground, R.color.app_icon_lesbian_background, R.color.app_icon_lesbian_ink, R.raw.app_icon_lesbian_banner),
    GAY_MEN("gay_men", "icon.GayMen", Res.string.app_icon_gay_men, R.mipmap.app_icon_gay_men, R.drawable.app_icon_gay_men_foreground, R.color.app_icon_gay_men_background, R.color.app_icon_gay_men_ink, R.raw.app_icon_gay_men_banner),
    BI("bi", "icon.Bi", Res.string.app_icon_bi, R.mipmap.app_icon_bi, R.drawable.app_icon_bi_foreground, R.color.app_icon_bi_background, R.color.app_icon_bi_ink, R.raw.app_icon_bi_banner),
    PAN("pan", "icon.Pan", Res.string.app_icon_pan, R.mipmap.app_icon_pan, R.drawable.app_icon_pan_foreground, R.color.app_icon_pan_background, R.color.app_icon_pan_ink, R.raw.app_icon_pan_banner),
    ACE("ace", "icon.Ace", Res.string.app_icon_ace, R.mipmap.app_icon_ace, R.drawable.app_icon_ace_foreground, R.color.app_icon_ace_background, R.color.app_icon_ace_ink, R.raw.app_icon_ace_banner);

    private fun component(context: Context) = ComponentName(context.packageName, "$PACKAGE.$alias")

    /** Puts this icon on the home screen, if another one is there. Closes the app if it was opened with that one. */
    fun apply(context: Context) {
        val packages = context.packageManager
        // The chosen one first. The app is never without an icon in between
        val changes = (listOf(this) + (entries - this)).mapNotNull { icon ->
            val state = when {
                icon == this && icon == DEFAULT -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                icon == this -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                icon == DEFAULT -> PackageManager.COMPONENT_ENABLED_STATE_DISABLED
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

    companion object {
        // Of the code, which is not that of the variant that is installed
        private const val PACKAGE = "org.eu.nl.syu.yareader"
        private val log = SRLog.create("appicon")

        val DEFAULT = MIDNIGHT
        val COLORS = entries.subList(MIDNIGHT.ordinal, RAINBOW.ordinal)
        val PRIDE = entries.subList(RAINBOW.ordinal, entries.size)

        fun of(code: String?) = entries.firstOrNull { it.code == code } ?: DEFAULT
    }
}

/** The icon that is chosen, for the places in the app that show it. */
val LocalAppIcon = staticCompositionLocalOf { AppIcon.DEFAULT }
