package org.eu.nl.syu.yareader

internal class ReaderAnimationStateHelper {
    fun stopActiveAnimation(
        lock: Any,
        currentAnimationProvider: () -> AbstractAnimation?,
        stopAnimation: () -> Unit,
        clearCurrentAnimation: () -> Unit,
        onStopped: () -> Unit = {}
    ): Boolean {
        synchronized(lock) {
            if (currentAnimationProvider() != null) {
                onStopped()
                stopAnimation()
                clearCurrentAnimation()
                return true
            }
        }
        return false
    }
}