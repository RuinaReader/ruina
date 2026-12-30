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

package org.eu.nl.syu.yareader.ui.screens.startup

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sin

/**
 * The pictures of the startup story: somebody walks through the night with a lantern,
 * to a house where the light is on.
 *
 * All coordinates are in a picture of [WIDTH] x [HEIGHT]. The landscape is painted once into a
 * bitmap ([paintLandscape]); the walker is drawn over it for every frame ([drawWalker]).
 */
internal class StoryPlates {
    private val paint = Paint()
    private val line = Paint().apply {
        style = PaintingStyle.Stroke
        strokeCap = StrokeCap.Round
    }
    private val path = Path()
    private val glow = Paint().apply {
        shader = RadialGradientShader(
            Offset.Zero, LANTERN_REACH, listOf(Color(0xBFFFC85F), Color(0x3DFFBE5A), Color(0x00FFBE5A)), listOf(0f, .35f, 1f)
        )
    }
    private val doorGlow = Paint().apply {
        shader = RadialGradientShader(Offset.Zero, 120f, listOf(Color(0x80FFD078), Color(0x00FFD078)))
    }

    /** @param walked how far the walker is, 0..1. The view moves along. */
    fun paintLandscape(canvas: Canvas, walked: Float) {
        val camera = walked * WALK_LENGTH
        SKY.forEachIndexed { i, color ->
            paint.color = Color(color)
            hill { x -> if (i == 0) 0f else 30f + i * 52f + sin(x / 60f + i * 2 + walked * 1.5f) * 9f }
            canvas.drawPath(path, paint)
        }
        paint.color = Color(0xFFE8E6DA.toInt())
        for (i in 0 until STARS) {
            if (i / STARS.toFloat() >= .25f + walked) break
            canvas.drawCircle(Offset(noise(i, 12.9898) * WIDTH, noise(i, 78.233) * 195f), if (i % 7 == 0) 1.7f else .9f, paint)
        }
        val moonY = 205f - walked * 125f
        paint.color = Color(0x21F0E8CD)
        canvas.drawCircle(Offset(92f, moonY), 50f, paint)
        paint.color = Color(0xFFF0E8CD.toInt())
        canvas.drawCircle(Offset(92f, moonY), 34f, paint)
        paint.color = Color(0xFFDDD3B4.toInt())
        canvas.drawCircle(Offset(82f, moonY - 9f), 6f, paint)
        canvas.drawCircle(Offset(101f, moonY + 8f), 8f, paint)
        canvas.drawCircle(Offset(98f, moonY - 15f), 3.4f, paint)

        ridge(canvas, camera, .22f, 268f, 20f, 0xFF1F3E63.toInt(), 0f)
        ridge(canvas, camera, .5f, 296f, 15f, 0xFF15294B.toInt(), .62f)
        ridge(canvas, camera, 1f, GROUND, GROUND_WAVE, INK, 0f)
        val houseX = 820f - camera
        if (houseX < 420f) paintHouse(canvas, houseX)
        paint.color = Color(INK)
        for (n in floor(camera / 9f).toInt()..ceil((camera + WIDTH) / 9f).toInt()) {
            val x = n * 9f - camera
            val height = (abs(sin(n * 12.9)) * 4375.5 % 1.0).toFloat()
            val y = groundAt(x, camera)
            path.rewind()
            path.moveTo(x - 1.5f, y + 2f)
            path.lineTo(x + height * 5f - 2f, y - 4f - height * 8f)
            path.lineTo(x + 1.8f, y + 2f)
            canvas.drawPath(path, paint)
        }
    }

    /** @param stride seconds the walker has been walking; stands still when it stops changing. */
    fun drawWalker(canvas: Canvas, walked: Float, x: Float, stride: Float) {
        val y = groundAt(x, walked * WALK_LENGTH) + 1f
        val step = sin(stride * 7f)
        val bob = abs(step) * 1.6f
        canvas.save()
        canvas.translate(x + 19f, y - 22f)
        canvas.drawCircle(Offset(0f, 0f), LANTERN_REACH, glow)
        canvas.restore()

        line.color = Color(0xFF081126.toInt())
        line.strokeWidth = 3.4f
        canvas.drawLine(Offset(x, y - 16f - bob), Offset(x + step * 7f, y), line)
        canvas.drawLine(Offset(x, y - 16f - bob), Offset(x - step * 7f, y), line)

        paint.color = Color(COAT)
        path.rewind()
        path.moveTo(x - 1f, y - 43f - bob)
        path.quadraticTo(x - 13f, y - 24f, x - 12f - step, y - 9f - bob)
        path.lineTo(x + 9f - step, y - 9f - bob)
        path.quadraticTo(x + 8f, y - 30f, x + 3f, y - 43f - bob)
        canvas.drawPath(path, paint)
        paint.color = Color(0xFFF0D9BC.toInt())
        canvas.drawCircle(Offset(x + 1.5f, y - 46f - bob), 5.4f, paint)
        paint.color = Color(COAT)
        path.rewind()
        path.moveTo(x + 6f, y - 50f - bob)
        path.quadraticTo(x - 1f, y - 63f - bob, x - 9f, y - 58f - bob)
        path.quadraticTo(x - 5f, y - 50f - bob, x - 5f, y - 43f - bob)
        canvas.drawPath(path, paint)

        line.color = Color(COAT)
        line.strokeWidth = 3f
        canvas.drawLine(Offset(x + 2f, y - 34f - bob), Offset(x + 17f, y - 31f - bob), line)
        line.color = Color(0xFF081126.toInt())
        line.strokeWidth = 1.2f
        canvas.drawLine(Offset(x + 18f, y - 32f - bob), Offset(x + 19f, y - 27f), line)
        paint.color = Color(0xFFFFE09A.toInt())
        canvas.drawRect(x + 15.5f, y - 27f, x + 22.5f, y - 18f, paint)
        canvas.drawRect(x + 15.5f, y - 27f, x + 22.5f, y - 18f, line)
    }

    /** The light that falls out of the door of the house on the last picture. */
    fun drawDoorLight(canvas: Canvas, open: Float) {
        if (open <= 0f) return
        canvas.save()
        canvas.translate(DOOR.center.x, DOOR.top + 30f)
        doorGlow.alpha = open.coerceIn(0f, 1f)
        canvas.drawCircle(Offset(0f, 0f), 120f, doorGlow)
        canvas.restore()
        paint.color = Color(DOOR_LIGHT)
        canvas.drawRect(DOOR.left, DOOR.top, DOOR.left + DOOR.width * open, DOOR.bottom, paint)
    }

    private fun paintHouse(canvas: Canvas, houseX: Float) {
        val x = houseX + 6f
        val y = 292f
        paint.color = Color(INK)
        canvas.drawRect(x - 46f, y - 4f, x + 64f, y + 56f, paint)
        paint.color = Color(0xFFC9483E.toInt())
        canvas.drawRect(x - 34f, y - 52f, x + 50f, y + 4f, paint)
        // The roof is an open book lying face down.
        paint.color = Color(0xFFF0E8CD.toInt())
        shape(x, y, 8f, -98f, -46f, -50f, -38f, -46f, 8f, -86f, 54f, -46f, 62f, -50f)
        canvas.drawPath(path, paint)
        paint.color = Color(INK)
        shape(x, y, 8f, -105f, -52f, -51f, -46f, -48f, 8f, -97f, 62f, -48f, 68f, -51f)
        canvas.drawPath(path, paint)
        paint.color = Color(0xFFF5B347.toInt())
        canvas.drawRect(x + 22f, y - 36f, x + 40f, y - 18f, paint)
        paint.color = Color(0xFFC9483E.toInt())
        canvas.drawRect(x + 30f, y - 36f, x + 32f, y - 18f, paint)
        canvas.drawRect(x + 22f, y - 28f, x + 40f, y - 26f, paint)
        paint.color = Color(0xFF7E2430.toInt())
        val shift = houseX - HOUSE_AT_THE_END
        canvas.drawRect(DOOR.left + shift, DOOR.top, DOOR.right + shift, DOOR.bottom, paint)
    }

    private fun ridge(canvas: Canvas, camera: Float, speed: Float, base: Float, wave: Float, color: Int, trees: Float) {
        val shift = camera * speed
        val height = { x: Float -> base + sin((x + shift) / 74f) * wave + sin((x + shift) / 31f + 2f) * wave * .35f }
        paint.color = Color(color)
        hill(height)
        canvas.drawPath(path, paint)
        if (trees <= 0f) return
        for (n in floor(shift / 23f).toInt() - 1..ceil((shift + WIDTH) / 23f).toInt() + 1) {
            val random = (abs(sin(n * 127.1)) * 43758.5 % 1.0).toFloat()
            if (random >= trees) continue
            val x = n * 23f - shift + random * 14f
            val size = 15f + random * 34f
            val y = height(x) + 4f
            for (q in 0..2) {
                val half = size * (.3f - q * .06f)
                path.rewind()
                path.moveTo(x - half, y - size * q * .28f)
                path.lineTo(x, y - size * (.5f + q * .28f))
                path.lineTo(x + half, y - size * q * .28f)
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun groundAt(x: Float, camera: Float) =
        GROUND + sin((x + camera) / 74f) * GROUND_WAVE + sin((x + camera) / 31f + 2f) * GROUND_WAVE * .35f

    private inline fun hill(height: (Float) -> Float) {
        path.rewind()
        path.moveTo(-6f, HEIGHT + 6f)
        var x = -6f
        while (x <= WIDTH + 6f) {
            path.lineTo(x, height(x))
            x += 6f
        }
        path.lineTo(WIDTH + 6f, HEIGHT + 6f)
        path.close()
    }

    private fun shape(x: Float, y: Float, vararg points: Float) {
        path.rewind()
        for (i in points.indices step 2) {
            if (i == 0) path.moveTo(x + points[0], y + points[1]) else path.lineTo(x + points[i], y + points[i + 1])
        }
        path.close()
    }

    private fun noise(i: Int, seed: Double) = (abs(sin(i * seed + 4.7) * 43758.5) % 1.0).toFloat()

    companion object {
        const val WIDTH = 300f
        const val HEIGHT = 428f
        val DOOR = Rect(196f, 252f, 218f, 292f)
        const val DOOR_LIGHT = 0xFFFFE2A0.toInt()

        private const val WALK_LENGTH = 620f
        private const val HOUSE_AT_THE_END = 200f
        private const val GROUND = 330f
        private const val GROUND_WAVE = 9f
        private const val LANTERN_REACH = 74f
        private const val STARS = 46
        private const val INK = 0xFF0B1733.toInt()
        private const val COAT = 0xFFD9503F.toInt()
        private val SKY = intArrayOf(
            0xFF142145.toInt(), 0xFF1A2C56.toInt(), 0xFF213A67.toInt(), 0xFF2B4B78.toInt(), 0xFF3A6089.toInt()
        )
    }
}
