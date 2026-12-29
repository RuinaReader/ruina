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

package org.eu.nl.syu.yareader.reader

import kotlin.math.abs

/**
 * How far a page has been moved, by a finger or by itself.
 *
 * It moves by the time that has passed and not by the number of frames, so it takes equally long on every screen.
 *
 * @param end how far it can go, in pixels
 */
class PageMotion(end: Int) {
    private val end = end.coerceAtLeast(0).toFloat()
    private var at = 0f
    private var speed = 0f
    private var acceleration = 0f
    private var isForward = true

    val position: Int get() = at.toInt()

    /** Whether it has come to its end, or has stopped on the way. */
    var isDone = false
        private set

    fun moveTo(position: Int) {
        at = position.toFloat().coerceIn(0f, end)
    }

    /**
     * Lets it go by itself from where it is.
     *
     * @param isForward to its end, or back to the start
     * @param speed in pixels per millisecond
     * @param acceleration in pixels per millisecond². It stops when a negative one has used up the speed
     */
    fun start(isForward: Boolean, speed: Float, acceleration: Float = 0f) {
        this.isForward = isForward
        this.speed = speed
        this.acceleration = acceleration
        isDone = false
    }

    /** @param time how long ago it was moved the last time, in milliseconds */
    fun advance(time: Long) {
        if (isDone)
            return
        // After a hitch it goes on from where it was seen
        val passed = time.coerceIn(0, LONGEST_STEP).toFloat()
        speed = (speed + acceleration * passed).coerceIn(0f, MAX_SPEED)
        at = (if (isForward) at + speed * passed else at - speed * passed).coerceIn(0f, end)
        isDone = speed <= 0f || at == (if (isForward) end else 0f)
    }

    companion object {
        private const val LONGEST_STEP = 50L

        /** In pixels per millisecond. */
        private const val MAX_SPEED = 30f

        /** The speed of a finger, in pixels per millisecond. */
        fun speedOf(distance: Float, time: Long): Float = abs(distance) / time.coerceAtLeast(1)
    }
}
