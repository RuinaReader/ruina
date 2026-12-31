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
package org.eu.nl.syu.yareader.desktop.window

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.LocalAppIcon
import org.eu.nl.syu.yareader.ui.components.Incognito
import org.eu.nl.syu.yareader.ui.components.LocalIncognito
import org.eu.nl.syu.yareader.ui.components.RuinaBanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class StillBannerTest {

    /** A page that still moves in. */
    private class Arriving : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.STARTED }
    }

    private val PixelMap.all get() = (0 until width).flatMap { x -> (0 until height).map { this[x, it] } }.filter { it.alpha > .9f }

    private fun Color.isGray() = abs(red - green) < .03f && abs(green - blue) < .03f

    @Test
    fun `the name is there while the page still moves in, and gray in incognito`() = runDesktopComposeUiTest(300, 120) {
        var isIncognito by mutableStateOf(false)
        setContent {
            CompositionLocalProvider(
                LocalLifecycleOwner provides Arriving(), LocalAppIcon provides AppIcon.MIDNIGHT,
                LocalIncognito provides Incognito(isOn = isIncognito, isGray = true)
            ) { RuinaBanner(Modifier.width(280.dp), isStill = true) }
        }
        fun pixels() = onRoot().captureToImage().toPixelMap()
        waitUntil(timeoutMillis = 5000) { pixels().all.any { !it.isGray() } }
        // The dark letters on the light ribbon, right of the book
        val inColor = pixels()
        val ribbon = (110 until 240).flatMap { x -> (20 until 75).map { inColor[x, it] } }
        assertTrue(ribbon.count { it.alpha > .9f && it.red + it.green + it.blue < .9f } > 200)

        isIncognito = true
        waitUntil(timeoutMillis = 5000) { pixels().all.none { !it.isGray() } }
        assertEquals(inColor.all.size, pixels().all.size)
    }
}
