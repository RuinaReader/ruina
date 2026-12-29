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

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource

/**
 * The icons of the app to choose from. The files of an icon are made by `icons_src/ruina/make.py`. On Android each needs a
 * `LauncherIcon` too.
 *
 * @property mark the drawing without its background.
 * @property ink the color of the line under the pages, which can be read on the background.
 */
enum class AppIcon(val code: String, val title: StringResource, val mark: DrawableResource, val background: Color, val ink: Color) {
    MIDNIGHT("midnight", Res.string.app_icon_midnight, Res.drawable.app_icon_midnight, Color(0xFF1B2438), Color(0xFFE9E2D3)),
    ONYX("onyx", Res.string.app_icon_onyx, Res.drawable.app_icon_onyx, Color(0xFF1A1918), Color(0xFFCFC6B4)),
    HARBOUR("harbour", Res.string.app_icon_harbour, Res.drawable.app_icon_harbour, Color(0xFF27435F), Color(0xFFE2E8EA)),
    FOREST("forest", Res.string.app_icon_forest, Res.drawable.app_icon_forest, Color(0xFF23382F), Color(0xFFE3E5D6)),
    CRIMSON("crimson", Res.string.app_icon_crimson, Res.drawable.app_icon_crimson, Color(0xFF5B1F24), Color(0xFFEEDFD3)),
    PLUM("plum", Res.string.app_icon_plum, Res.drawable.app_icon_plum, Color(0xFF33283F), Color(0xFFE4DDE8)),
    WALNUT("walnut", Res.string.app_icon_walnut, Res.drawable.app_icon_walnut, Color(0xFF3A2A1E), Color(0xFFE8DCC6)),
    RUST("rust", Res.string.app_icon_rust, Res.drawable.app_icon_rust, Color(0xFF8A4526), Color(0xFFF2E6D6)),
    OCHRE("ochre", Res.string.app_icon_ochre, Res.drawable.app_icon_ochre, Color(0xFFD2AC55), Color(0xFF2F2618)),
    LINEN("linen", Res.string.app_icon_linen, Res.drawable.app_icon_linen, Color(0xFFE6E1D7), Color(0xFF33343A)),

    RAINBOW("rainbow", Res.string.app_icon_rainbow, Res.drawable.app_icon_rainbow, Color(0xFF1B1B33), Color(0xFFFFF6E6)),
    TRANS("trans", Res.string.app_icon_trans, Res.drawable.app_icon_trans, Color(0xFF24304F), Color(0xFFFFF6F8)),
    NONBINARY("nonbinary", Res.string.app_icon_nonbinary, Res.drawable.app_icon_nonbinary, Color(0xFF5B4B80), Color(0xFFFFFBE0)),
    LESBIAN("lesbian", Res.string.app_icon_lesbian, Res.drawable.app_icon_lesbian, Color(0xFF3A1230), Color(0xFFFFF3EC)),
    GAY_MEN("gay_men", Res.string.app_icon_gay_men, Res.drawable.app_icon_gay_men, Color(0xFF10263A), Color(0xFFF1FBF8)),
    BI("bi", Res.string.app_icon_bi, Res.drawable.app_icon_bi, Color(0xFF1C1638), Color(0xFFFBF0F8)),
    PAN("pan", Res.string.app_icon_pan, Res.drawable.app_icon_pan, Color(0xFF2B1B3D), Color(0xFFFFF6E6)),
    ACE("ace", Res.string.app_icon_ace, Res.drawable.app_icon_ace, Color(0xFF5C4A6E), Color(0xFFFFFFFF));

    /** The paths of its banner, see RuinaBanner. */
    suspend fun readBanner(): List<List<String>> = partsOf(Res.readBytes("files/$bannerFile").decodeToString())

    val bannerFile get() = "app_icon_${code}_banner.txt"

    companion object {
        val DEFAULT = MIDNIGHT
        val COLORS = entries.subList(MIDNIGHT.ordinal, RAINBOW.ordinal)
        val PRIDE = entries.subList(RAINBOW.ordinal, entries.size)

        fun of(code: String?) = entries.firstOrNull { it.code == code } ?: DEFAULT

        /** Of each path of a banner: which part it belongs to, how it is filled, its stroke, the width of that, and the path. */
        fun partsOf(banner: String): List<List<String>> = banner.lines().map { it.split('\t') }.filter { it.size == 5 }
    }
}

/** The icon that is chosen, for the places in the app that show it. */
val LocalAppIcon = staticCompositionLocalOf { AppIcon.DEFAULT }
