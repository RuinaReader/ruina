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

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class AppIconTest {

    private val manifest = File("src/main/AndroidManifest.xml").readText()
    private val aliases = Regex("""<activity-alias\s+android:name="\.([^"]+)"\s+android:enabled="([^"]+)"[^>]*?android:icon="@mipmap/app_icon_([^"]+)"""")
        .findAll(manifest).map { it.groupValues.drop(1) }.toList()

    /** One without an alias would take the app off the home screen. */
    @Test
    fun everyIconHasItsAliasInTheManifest() {
        assertEquals(AppIcon.entries.map { listOf(it.alias, (it == AppIcon.DEFAULT).toString(), it.code) }, aliases)
    }

    /** The colours are known to the launcher and to the app. */
    @Test
    fun theColorsAreThoseOfTheDrawings() {
        val colors = Regex("""name="app_icon_(\w+)">#(\w{6})<""").findAll(File("src/main/res/values/app_icons.xml").readText())
            .associate { it.groupValues[1] to Color(it.groupValues[2].toLong(16) or 0xFF000000) }
        assertEquals(colors, AppIcon.entries.flatMap { listOf("${it.code}_background" to it.background, "${it.code}_ink" to it.ink) }.toMap())
    }

    @Test
    fun anUnknownIconIsTheDefault() {
        assertEquals(AppIcon.DEFAULT, AppIcon.of(null))
        assertEquals(AppIcon.DEFAULT, AppIcon.of("something newer"))
    }

    @Test
    fun allIconsCanBeChosen() {
        assertEquals(AppIcon.entries.toList(), AppIcon.COLORS + AppIcon.PRIDE)
    }
}
