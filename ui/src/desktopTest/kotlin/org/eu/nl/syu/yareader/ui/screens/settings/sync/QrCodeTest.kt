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
package org.eu.nl.syu.yareader.ui.screens.settings.sync

import org.eu.nl.syu.yareader.sync.direct.Address
import org.eu.nl.syu.yareader.sync.direct.PairingCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin

class QrCodeTest {
    private val text = PairingCode(
        Address("0123456789abcdef".repeat(4), "https://use1-1.relay.n0.iroh.link./", listOf("192.168.178.123:47811", "10.42.0.145:47811")),
        ByteArray(PairingCode.SEED_SIZE) { (it * 37).toByte() }
    ).toString()

    /** A picture like that of a camera: turned, not sharp, not evenly lit, with noise, and with an icon in the middle. */
    private fun photo(turn: Double, square: Double, width: Int = 1280, height: Int = 960): ByteArray {
        val code = qrCodeOf(text)
        val random = Random(3)
        return ByteArray(width * height) { i ->
            var sum = 0.0
            for (dx in 0..1) for (dy in 0..1) {
                val x = i % width - width / 2.0 + dx * .7
                val y = i / width - height / 2.0 + dy * .7
                val u = Math.floor((x * cos(turn) + y * sin(turn)) / square + code.width / 2.0).toInt()
                val v = Math.floor((-x * sin(turn) + y * cos(turn)) / square + code.height / 2.0).toInt()
                val hole = (code.width - holeOf(code.width)) / 2
                val isIcon = u in hole until code.width - hole && v in hole until code.width - hole
                sum += if (isIcon) 60.0 + 120 * ((u + v) % 2) else if (u in 0 until code.width && v in 0 until code.height && code[u, v]) 45.0 else 205.0
            }
            (sum / 4 * (.75 + .25 * (i % width) / width) + random.nextGaussian() * 7).coerceIn(0.0, 255.0).toInt().toByte()
        }
    }

    @Test
    fun theCameraReadsTheCode() {
        assertTrue("${qrCodeOf(text).width} squares", qrCodeOf(text).width <= 49)
        for (turn in listOf(0.0, .12, 1.5, 3.3)) for (square in listOf(5.0, 9.0))
            assertEquals("turned by $turn, $square pixels", text, CodeReader().read(photo(turn, square), 1280, 1280, 960))
    }

    @Test
    fun aPictureWithoutACodeIsNothing() {
        assertNull(CodeReader().read(ByteArray(640 * 480) { (it % 251).toByte() }, 640, 640, 480))
    }
}
