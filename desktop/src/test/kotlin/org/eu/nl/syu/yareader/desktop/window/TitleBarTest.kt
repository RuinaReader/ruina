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

package org.eu.nl.syu.yareader.desktop.window

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.ui.components.WindowButtons
import org.junit.Assert.assertEquals
import org.junit.Test

/** The page in place of a title bar. */
@OptIn(ExperimentalTestApi::class)
class TitleBarTest {
    private val done = mutableListOf<String>()

    private val actions = object : WindowActions {
        override val isMaximized = false
        override fun minimize() { done += "minimize" }
        override fun toggleMaximized() { done += "maximize" }
        override fun close() { done += "close" }
        override fun follow(grip: WindowGrip) { done += grip.name }
    }

    private fun MouseInjectionScope.drag(from: Offset) {
        moveTo(from)
        press()
        repeat(10) { moveBy(Offset(4f, 2f)) }
        release()
    }

    @Test
    fun `empty space at the top moves the window, and nothing else does`() = runDesktopComposeUiTest(WIDTH, HEIGHT) {
        setContent {
            PageAsTitleBar(actions) { Box(Modifier.size(100.dp, 40.dp).clickable { done += "page" }) }
        }
        val page = onAllNodes(isRoot()).onFirst()
        page.performMouseInput { drag(Offset(300f, 20f)) }
        assertEquals(listOf("WHOLE"), done)
        page.performMouseInput { drag(Offset(300f, 200f)) }
        page.performMouseInput { drag(Offset(50f, 20f)) }
        assertEquals(listOf("WHOLE", "page"), done)
        page.performMouseInput { doubleClick(Offset(300f, 20f)) }
        assertEquals("maximize", done.last())
        page.performMouseInput { doubleClick(Offset(300f, 200f)) }
        assertEquals(3, done.size)
    }

    @Test
    fun `the edges and the buttons`() = runDesktopComposeUiTest(WIDTH, HEIGHT) {
        setContent {
            MaterialTheme {
                PageAsTitleBar(actions) {
                    WindowButtonsRow(WindowButtons(), actions)
                    WindowEdge(actions)
                }
            }
        }
        val page = onAllNodes(isRoot()).onFirst()
        for (at in listOf(Offset(1f, 1f), Offset(200f, 1f), Offset(WIDTH - 1f, 150f), Offset(WIDTH - 1f, HEIGHT - 1f))) page.performMouseInput { drag(at) }
        assertEquals(listOf("TOP_LEFT", "TOP", "RIGHT", "BOTTOM_RIGHT"), done)
        done.clear()
        for (name in listOf("Minimize", "Maximize", "Close the window")) onNode(hasContentDescription(name)).performMouseInput { click() }
        assertEquals(listOf("minimize", "maximize", "close"), done)
    }

    private companion object {
        const val WIDTH = 400
        const val HEIGHT = 300
    }
}
