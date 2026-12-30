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

import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.view.doOnPreDraw
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.core.animationsEnabled
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.viewmodel.StartupPhase
import kotlin.math.max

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
    private val subject: OpeningBook?,
    private val isFirstStart: Boolean = false
) {
    private val signals = OpeningSignals()

    /** It can wait for as long as it takes. A story is over at some point. */
    val showsBook: Boolean
        get() = subject != null

    private var view: OpeningBookView? = null
    private var showContent: (() -> Unit)? = null

    /** @param finished called when the book is gone, but not after [remove]. */
    fun play(showContent: () -> Unit, finished: () -> Unit) {
        this.showContent = showContent
        val opening = OpeningBookView(
            context = activity,
            signals = signals,
            createScene = { book ->
                val pictures = openingPictures(activity)
                when {
                    subject != null -> LastBookScene(pictures, book, signals, subject)
                    isFirstStart -> FirstStartScene(
                        pictures, book, signals, bannerFile = readBannerFile(),
                        // Since Android 12 the system shows the icon at the start, and not the closed book
                        beginsWithClosedBook = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                    )
                    else -> StoryScene(pictures, book, signals)
                }
            },
            launchPicture = when {
                subject?.isLaunch == false -> null
                isFirstStart && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> R.color.startup_desk
                else -> R.drawable.startup_window
            },
            onFinished = {
                view = null
                showContentOnce()
                finished()
            }
        )
        view = opening
        (activity.window.decorView as ViewGroup).addView(
            opening, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        // The closed book is on screen with the first frame of the window, and moves on a thread of its own
        opening.doOnPreDraw { opening.post(::showContentOnce) }
        opening.postDelayed(::showContentOnce, FIRST_FRAME_TIMEOUT)
    }

    private fun readBannerFile(): String =
        activity.assets.open("composeResources/org.eu.nl.syu.yareader.ui.resources/files/${AppIcon.DEFAULT.bannerFile}").use { it.readBytes().decodeToString() }

    private fun showContentOnce() {
        val show = showContent ?: return
        showContent = null
        if (!activity.isFinishing && !activity.isDestroyed) show()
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

    /** @param percent how much of the book has been loaded. */
    fun load(percent: Int) {
        signals.loaded = max(signals.loaded, percent / 100f)
    }

    /** @param isSamePage the reader shows the page that the book was opened at: a tap on its picture counts there. */
    fun reveal(isSamePage: Boolean = false) {
        view?.reveal(isSamePage)
    }

    /** Without an ending: there is something the reader has to see now, or the screen is going away. */
    fun remove() {
        view?.remove()
        view = null
        if (activity.isFinishing || activity.isDestroyed) showContent = null
        showContentOnce()
    }

    companion object {
        private const val FIRST_FRAME_TIMEOUT = 400L

        /**
         * @param lastBook the book the app is about to reopen; null if it opens the library.
         * @return null if the device or the app is set not to show this.
         */
        fun create(activity: Activity, lastBook: LastBookSnapshot?): StartupOpening? =
            if (isWanted(activity, isStory = lastBook == null)) StartupOpening(activity, lastBook, lastBook) else null

        /** For the start that leads to the questions of a new installation. */
        fun createForFirstStart(activity: Activity): StartupOpening? =
            if (isWanted(activity, isStory = true)) StartupOpening(activity, null, null, isFirstStart = true) else null

        /** The same once more, because somebody wants to see it: whatever is set about animations. */
        fun createReplay(activity: Activity) = StartupOpening(activity, null, null, isFirstStart = true)

        /** For a file that was opened from another app: nothing is known about it yet but its name. */
        fun createForFile(activity: Activity, paperColor: Int, inkColor: Int, path: String): StartupOpening? =
            if (isWanted(activity)) StartupOpening(activity, null, UnknownBook(paperColor, inkColor, nameOf(path))) else null

        /** The address of a document often ends in a number instead of a name. */
        private fun nameOf(path: String): String =
            Uri.decode(path).substringAfterLast('/').substringAfterLast(':').substringBeforeLast('.')
                .takeIf { name -> name.any { it.isLetter() } }.orEmpty()

        /** For a book that is opened from the library. */
        fun create(activity: Activity, tappedBook: TappedBook): StartupOpening? =
            if (isWanted(activity)) StartupOpening(activity, null, tappedBook) else null

        private fun isWanted(activity: Activity, isStory: Boolean = false): Boolean {
            val code = activity.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(PropNames.App.OPENING_ANIMATION, null)
            return when (SettingsManager.OpeningAnimation.fromCode(code)) {
                SettingsManager.OpeningAnimation.ALL -> true
                SettingsManager.OpeningAnimation.BOOKS -> !isStory
                SettingsManager.OpeningAnimation.OFF -> false
            } && animationsEnabled(activity)
        }
    }
}

internal fun closedBook(context: Context, width: Int, height: Int) = ClosedBook(
    context.resources.displayMetrics.density, context.resources.getDimension(R.dimen.startup_book_width),
    context.resources.getDimension(R.dimen.startup_book_height), width, height, context.resources.configuration.fontScale
)

private fun openingPictures(context: Context): OpeningPictures {
    val options = BitmapFactory.Options().apply { inScaled = false }
    fun picture(id: Int) = BitmapFactory.decodeResource(context.resources, id, options).asImageBitmap()
    return OpeningPictures(picture(R.drawable.startup_cover), picture(R.drawable.startup_shadow)) { picture(R.drawable.startup_endpaper) }
}
