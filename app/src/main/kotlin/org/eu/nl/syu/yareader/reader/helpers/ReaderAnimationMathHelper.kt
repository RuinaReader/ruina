package org.eu.nl.syu.yareader.reader.helpers

import kotlin.math.abs

internal class ReaderAnimationMathHelper {
    fun computeScrollVelocity(avgFrameTime: Long, offset: Float, elapsedTimeMs: Long): Float {
        val safeElapsed = if (elapsedTimeMs <= 0L) 1f else elapsedTimeMs.toFloat()
        return abs(avgFrameTime * offset / safeElapsed)
    }

    fun computeAnimationSpeed(avgFrameTime: Long, distancePx: Int, durationMs: Int): Float {
        if (distancePx <= 0 || durationMs <= 0) {
            return 0f
        }
        return (avgFrameTime * distancePx).toFloat() / durationMs.toFloat()
    }
}