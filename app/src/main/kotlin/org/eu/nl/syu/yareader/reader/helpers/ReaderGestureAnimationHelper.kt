package org.eu.nl.syu.yareader.reader.helpers

import kotlin.math.abs

internal class ReaderGestureAnimationHelper {
    fun isPageGestureTooSmall(vertPageShift: Boolean, dX: Int, dY: Int, threshold: Int): Boolean {
        return if (vertPageShift) abs(dY) < threshold else abs(dX) < threshold
    }

    fun resolvePageGestureDirection(vertPageShift: Boolean, dX: Int, dY: Int): Int {
        return if (vertPageShift) {
            if (dY < 0) 1 else -1
        } else {
            if (dX < 0) 1 else -1
        }
    }

    fun isScrollGestureTooSmall(dY: Int, threshold: Int): Boolean {
        return abs(dY) < threshold
    }

    fun resolveScrollGestureDirection(dY: Int): Int {
        return if (dY < 0) 1 else -1
    }
}