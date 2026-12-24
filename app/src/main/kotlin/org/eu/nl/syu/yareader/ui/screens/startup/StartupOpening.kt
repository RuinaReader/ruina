/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

import android.animation.ValueAnimator
import android.app.Activity
import android.os.Build
import android.provider.Settings
import android.view.ViewGroup
import org.eu.nl.syu.yareader.viewmodel.StartupPhase

/**
 * The opening book that covers the app while it starts, or while the reader opens a book.
 *
 * At startup [play] draws the first frame before the app builds its own screens, so there is
 * something to look at from the start. Tell it how far the app is with [follow], and call [reveal]
 * when the screen behind it can be seen.
 *
 * @property lastBook the book the app reopens; null if it is on its way to the library.
 */
internal class StartupOpening private constructor(
    private val activity: Activity,
    val lastBook: LastBookSnapshot?,
    private val tappedBook: TappedBook?
) {
    private val signals = OpeningSignals()
    private var view: OpeningBookView? = null
    private var showContent: (() -> Unit)? = null

    fun play(showContent: () -> Unit) {
        this.showContent = showContent
        val opening = OpeningBookView(
            context = activity,
            signals = signals,
            createScene = { book ->
                val subject = tappedBook ?: lastBook
                if (subject != null) LastBookScene(activity, book, signals, subject) else StoryScene(activity, book, signals)
            },
            isLaunch = tappedBook == null,
            onFirstFrame = ::showContentOnce,
            onFinished = {
                view = null
                showContentOnce()
            }
        )
        view = opening
        (activity.window.decorView as ViewGroup).addView(
            opening, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        // The app must not depend on the animation: go on if no frame gets through.
        opening.postDelayed(::showContentOnce, FIRST_FRAME_TIMEOUT)
    }

    private fun showContentOnce() {
        val show = showContent ?: return
        showContent = null
        show()
    }

    fun follow(phase: StartupPhase) {
        signals.step = when (phase) {
            StartupPhase.Idle, StartupPhase.ResolvingIntent, StartupPhase.LoadingSettings -> 0
            StartupPhase.BindingDatabase -> 1
            StartupPhase.ScanningStorage -> 2
            StartupPhase.InitializingEngine -> 3
            StartupPhase.PreparingUi -> 4
            StartupPhase.Ready -> OpeningSignals.STEPS
            StartupPhase.Failed -> signals.step
        }
    }

    fun reveal() {
        view?.reveal()
    }

    /** Without an ending: there is something the reader has to see now, or the screen is going away. */
    fun remove() {
        view?.remove()
        view = null
        showContentOnce()
    }

    companion object {
        private const val FIRST_FRAME_TIMEOUT = 700L

        /**
         * @param lastBook the book the app is about to reopen; null if it opens the library.
         * @return null if the device is set to show no animations.
         */
        fun create(activity: Activity, lastBook: LastBookSnapshot?): StartupOpening? {
            if (!animationsEnabled(activity)) return null
            return StartupOpening(activity, lastBook, null)
        }

        /** For a book that is opened from the library. */
        fun create(activity: Activity, tappedBook: TappedBook): StartupOpening? =
            if (animationsEnabled(activity)) StartupOpening(activity, null, tappedBook) else null

        private fun animationsEnabled(activity: Activity): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ValueAnimator.areAnimatorsEnabled()
            } else {
                Settings.Global.getFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
            }
    }
}
