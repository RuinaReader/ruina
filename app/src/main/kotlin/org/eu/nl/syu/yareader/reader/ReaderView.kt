/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

import android.annotation.SuppressLint
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Point
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.BatteryManager
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import androidx.core.graphics.Insets
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.eu.nl.syu.yareader.core.AssetResources
import org.eu.nl.syu.yareader.helpers.OnCloseListener
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.mygesturedetector.MyGestureDetector
import org.eu.nl.syu.yareader.animation.AbstractAnimation
import org.eu.nl.syu.yareader.animation.AnimationThread
import org.eu.nl.syu.yareader.animation.NaturalPageFlipAnimation
import org.eu.nl.syu.yareader.animation.PageFlipAnimation
import org.eu.nl.syu.yareader.animation.PageVertFlipAnimation
import org.eu.nl.syu.yareader.animation.ScrollAnimation
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.Recyclable
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.core.pageBackgrounds
import org.eu.nl.syu.yareader.db.LibraryAccess
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import org.eu.nl.syu.yareader.engine.BatteryCharger
import org.eu.nl.syu.yareader.engine.BatteryState
import org.eu.nl.syu.yareader.engine.EngineDocument
import org.eu.nl.syu.yareader.engine.EngineTask
import org.eu.nl.syu.yareader.image.BitmapAllocator
import org.eu.nl.syu.yareader.image.bitmap
import org.eu.nl.syu.yareader.library.bookStorage
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.settings.BrightnessControlType
import org.eu.nl.syu.yareader.settings.PageAnimationType
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.LibraryDatabase
import org.eu.nl.syu.yareader.reader.helpers.ImageViewer
import org.eu.nl.syu.yareader.reader.helpers.ReaderTtsBridge
import org.eu.nl.syu.yareader.reader.helpers.ReaderTtsLifecycle
import org.eu.nl.syu.yareader.tts.OnTTSCreatedListener
import org.eu.nl.syu.yareader.tts.OnTTSStatusListener
import org.eu.nl.syu.yareader.tts.TTSControlBinder
import org.eu.nl.syu.yareader.tts.TTSControlService
import org.eu.nl.syu.yareader.tts.TTSControlServiceAccessor
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.reader.nameResId
import org.eu.nl.syu.yareader.ui.screens.settings.nameResId
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
class ReaderView(
    context: Context,
    internal val host: ReaderHost,
    private val library: DBServiceAccessor,
    genres: GenresCollection? = null
) : SurfaceView(context), Recyclable {

    // public properties
    var readerViewModel: ReaderViewModel? = null
        set(value) {
            field = value
            pushBatteryStateToViewModel()
        }
    private var batteryState = BatteryState.NoBattery
    private var batteryChargeLevel = 0
    val isAnimationAllowed: Boolean
        get() = mAnimationAllowed || session.isScrollChosen

    internal val engineDocument: EngineDocument
        get() = session.document

    // private & internal properties
    /** Everything about the open book. This view shows its pages and has the gestures, keys and the voice. */
    internal val session = ReaderSession(
        library = Library(),
        storage = context.bookStorage,
        resources = AssetResources(context),
        backgrounds = context.pageBackgrounds,
        texts = SessionTexts,
        surface = Surface(),
        allocator = BitmapAllocator(),
        release = { it.bitmap.recycle() },
        genres = { genres },
        isIncognito = host.isIncognito,
        onNotCopied = { host.messages.showMessage(Res.string.failed_to_save_memory_stream) },
    )
    private val mScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var mGestureDetector: MyGestureDetector
    private var mResizeAllowed = true
    private var mLastRequestedWidth = 0
    private var mLastRequestedHeight = 0
    private var mLeftInWindow = 0
    private var mTopInWindow = 0
    private var mScreenShape = ScreenShape.PLAIN
    private var mStatusAccentColor: Int? = null
    private var mFullscreen = false
    private var mDPI = 160
    private var mSurfaceCreated = false

    // Held while drawing: the surface must not be taken away in the middle of it
    private val mSurfaceLocker = Any()
    private val mGestureListener = GestureListener()
    private lateinit var mAnimationThread: AnimationThread
    @Volatile
    private var mCurrentAnimation: AbstractAnimation? = null
    private val mAnimationLocker = Any()
    private var mImageViewer: ImageViewer? = null

    private val mReaderTtsLifecycle = ReaderTtsLifecycle(context)
    private val mReaderTtsBridge = ReaderTtsBridge(
        snapshotProvider = {
            ReaderTtsUiState(
                isActive = mTTSIsActive,
                isSpeaking = mTTSIsSpeaking,
                volume = mTTSVolume,
                maxVolume = mTTSMaxVolume,
                speechRate = mTTSSpeechRate
            )
        },
        playPauseAction = { toggleTTSPlayPause() },
        prevSentenceAction = { skipToPreviousTtsSentence() },
        nextSentenceAction = { skipToNextTtsSentence() },
        setVolumeAction = { volume -> setTtsVolume(volume) },
        setSpeechRateAction = { speechRate -> setTtsSpeechRate(speechRate) },
        stopAndCloseAction = { stopTTSAndClosePanel() },
        openOptionsAction = { host.navigation.openSettings() }
    )
    private var mTTSPanelVisible = false
    private var mSelectionPanelActive = false
    private var mBatteryReceiverRegistered = false
    private val mBatteryReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (Intent.ACTION_BATTERY_CHANGED != intent.action) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val computedLevel = if (level >= 0 && scale > 0) {
                ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
            } else {
                -1
            }
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val batteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL ||
                plugged != 0
            updateBatteryStateFromIntent(computedLevel, batteryCharging, plugged)
        }
    }
    private var mIsTouchScreenLocked = false
    private var mSensorBrightnessControlType = BrightnessControlType.None
    private var mCurrentBrightnessValue = -1
    private var mCurrentBrightnessPrevYPos = -1
    private var mUpdateBrightnessControlPrevYPos = -1
    private val mBrightnessResetRunnable = Runnable {
        stopBrightnessControl(0, 0)
        mCurrentBrightnessValue = -1
        host.device.brightness = mCurrentBrightnessValue
        showBrightnessIndicator()
    }
    private val mBrightnessIndicatorHandle = Handler(Looper.getMainLooper())
    private lateinit var mBrightnessHideRunnable: Runnable

    private var mSettings = SRProperties()
    private val haveAnyOpenPopups: Boolean
        get() {
            return mTTSIsActive
        }

    private fun toggleTTSPlayPause() {
        mTTSControlServiceAccessor?.runWithService(
            object : TTSControlServiceAccessor.Callback {
                override fun run(ttsbinder: TTSControlBinder) {
                    ttsbinder.getState(object :
                        TTSControlService.RetrieveStateCallback {
                        override fun onResult(state: TTSControlService.State?) {
                            if (TTSControlService.State.PLAYING != state) {
                                mTTSSelection?.let {
                                    ttsbinder.say(it.text, null)
                                }
                            } else {
                                ttsbinder.pause(null)
                            }
                        }
                    })
                }
            }
        )
    }

    private fun skipToPreviousTtsSentence() {
        context.sendBroadcast(Intent(TTSControlService.TTS_CONTROL_ACTION_SKIP_PREV).apply {
            setPackage(context.packageName)
        })
    }

    private fun skipToNextTtsSentence() {
        context.sendBroadcast(Intent(TTSControlService.TTS_CONTROL_ACTION_SKIP_NEXT).apply {
            setPackage(context.packageName)
        })
    }

    private fun setTtsVolume(volume: Int) {
        val clamped = volume.coerceIn(0, mTTSMaxVolume)
        mTTSControlServiceAccessor?.runWithService(
            object : TTSControlServiceAccessor.Callback {
                override fun run(ttsbinder: TTSControlBinder) {
                    ttsbinder.setVolume(clamped)
                }
            }
        )
    }

    private fun setTtsSpeechRate(speechRate: Float) {
        val rate = Utils.findNearestValue(TTS_SPEECH_RATE_VALUES, speechRate)
        mTTSControlServiceAccessor?.runWithService(
            object : TTSControlServiceAccessor.Callback {
                override fun run(ttsbinder: TTSControlBinder) {
                    ttsbinder.setSpeechRate(rate, null)
                }
            }
        )
    }

    /// The animation is ready, it can be either running or not
    private val isAnimationUsed: Boolean
        get() = mCurrentAnimation != null

    /// Animation is in progress
    private val isAnimationInProgress: Boolean
        get() = mAnimationThread.isAnimationActive

    // Reader View customizable options
    private var mAnimationAllowed = true
    private var mPageAnimationType = PageAnimationType.Slide
    private var mHorizDeadIndent = 0
    private var mVertDeadIndent = 0
    private var isDoubleTapForActionsAllowed = false
        set(value) {
            mGestureDetector.setOnDoubleTapListener(if (value) mGestureListener else null)
            field = value
        }
    private var isDoubleTapForSelectionStart = false
        set(value) {
            mGestureDetector.setOnDoubleTapListener(if (value) mGestureListener else null)
            field = value
        }
    private var mIsLongTapForActionsAllowed = false
    private var mIsLongTapForSelectionStart = false
    private val mSingleTapActions = arrayOfNulls<ReaderAction?>(9)
    private val mLongTapActions = arrayOfNulls<ReaderAction?>(9)
    private val mDoubleTapActions = arrayOfNulls<ReaderAction?>(9)
    private val mKeySinglePressActions = HashMap<Int, ReaderAction?>()
    private val mKeyLongPressActions = HashMap<Int, ReaderAction?>()
    private var mAllowVolumeKeys = true
    private var mHandleLongKeyPress = false

    // Text selection stuff
    private var mSelectionStickyWordBoundaries = false
    private var mSelectionGestureCompleted = false
    private var mTextSelectHandleLeftDrawable: Drawable? = null
    private var mTextSelectHandleRightDrawable: Drawable? = null
    private var mTextSelectHandleLeftBounds = Rect()
    private var mTextSelectHandleLeftPadding = Rect()
    private var mTextSelectHandleRightBounds = Rect()
    private var mTextSelectHandleRightPadding = Rect()
    private var mTextSelectionIsDraggingLeftHandle = false
    private var mTextSelectionIsDraggingRightHandle = false
    private var mTextSelectionLeftHandleStartPos = Point()
    private var mTextSelectionRightHandleStartPos = Point()
    private var mSystemGestureExclusionRects = ArrayList<Rect>(2)

    // TTS stuff
    private var mTTSControlServiceAccessor: TTSControlServiceAccessor? = null
    private var mTTSIsSpeaking = false
    private var mTTSEngine = ""
    private var mTTSVoice = ""
    private var mTTSForceLang = ""
    private var mTTSCurrentLanguage = ""
    private var mTTSCurrentVoiceName = ""
    private var mTTSUseDocLang = true
    private var mTTSSpeechRate = 1f
    private var mTTSSpeechRateIdx = 23
    private var mTTSUseEndOfSentenceWorkaround = false
    private var mTTSUseDictionary = false
    private var mTTSUseImmobilityTimeout = false
    private var mTTSImmobilityTimeoutValue = 60
    private var mTTSState = TTSControlService.State.STOPPED
    private var mTTSVolume = 0
    private var mTTSMaxVolume = 100
    private var mTTSSelection: Selection? = null
    private val mTTSIsActive
        get() = mTTSPanelVisible
    private val mTTSStatusListener = object : OnTTSStatusListener {
        override fun onUtteranceStart() {
            mTTSIsSpeaking = true
        }

        override fun onUtteranceDone() {
        }

        override fun onError(errorCode: Int) {
            BackgroundThread.postGUI { host.messages.showMessage(Res.string.tts_failed) }
        }

        override fun onStateChanged(state: TTSControlService.State) {
            mTTSState = state
            mTTSIsSpeaking = when (state) {
                TTSControlService.State.PLAYING -> {
                    true
                }

                TTSControlService.State.PAUSED,
                TTSControlService.State.STOPPED -> {
                    false
                }
            }
            val isSpeaking = mTTSIsSpeaking
            BackgroundThread.postGUI { readerViewModel?.isReadingAloud?.value = isSpeaking }
        }

        override fun onVolumeChanged(currentVolume: Int, maxVolume: Int) {
            mTTSVolume = currentVolume
            mTTSMaxVolume = maxVolume
        }

        override fun onSpeechRateChanged(speechRate: Float) {
            mTTSSpeechRate = speechRate
            mTTSSpeechRateIdx = Utils.findNearestIndex(TTS_SPEECH_RATE_VALUES, mTTSSpeechRate)
            BackgroundThread.postGUI {
                host.settings.setSetting(PropNames.App.TTS_SPEED, mTTSSpeechRate.toString(), false)
            }
        }

        override fun onAudioFocusLost() {
        }

        override fun onAudioFocusRestored() {
        }

        override fun onCurrentSentenceRequested(ttsbinder: TTSControlBinder) {
            mTTSSelection?.let {
                ttsbinder.say(it.text, null)
            } ?: run {
                session.run(ReaderCommand.DCMD_SELECT_FIRST_SENTENCE, ReaderCommand.DCMD_SELECT_FLAG_DONT_CHANGE_POS, isDrawn = false) {
                    BackgroundThread.postBackground {
                        mTTSSelection = session.document.getSelection()
                        mTTSSelection?.let {
                            BackgroundThread.postGUI {
                                session.goTo(it)
                            }
                            ttsbinder.say(it.text, null)
                        }
                    }
                }
            }
        }

        override fun onNextSentenceRequested(ttsbinder: TTSControlBinder) {
            session.run(ReaderCommand.DCMD_SELECT_NEXT_SENTENCE, ReaderCommand.DCMD_SELECT_FLAG_DONT_CHANGE_POS, isDrawn = false) {
                BackgroundThread.postBackground {
                    mTTSSelection = session.document.getSelection()
                    mTTSSelection?.let {
                        BackgroundThread.postGUI {
                            if (isAnimationAllowed && mResizeAllowed)
                                animateScrollTo(it)
                            else
                                session.goTo(it)
                        }
                        if (mTTSIsSpeaking) {
                            ttsbinder.say(it.text, null)
                        }
                    }
                }
            }
        }

        override fun onPreviousSentenceRequested(ttsbinder: TTSControlBinder) {
            session.run(ReaderCommand.DCMD_SELECT_PREV_SENTENCE, ReaderCommand.DCMD_SELECT_FLAG_DONT_CHANGE_POS, isDrawn = false) {
                BackgroundThread.postBackground {
                    mTTSSelection = session.document.getSelection()
                    mTTSSelection?.let {
                        BackgroundThread.postGUI {
                            if (isAnimationAllowed && mResizeAllowed)
                                animateScrollTo(it)
                            else
                                session.goTo(it)
                        }
                        if (mTTSIsSpeaking) {
                            ttsbinder.say(it.text, null)
                        }
                    }
                }
            }
        }

        override fun onStopRequested(ttsbinder: TTSControlBinder) {
            stopTTSAndClosePanel()
        }

    }

    private inner class SurfaceCallback : SurfaceHolder.Callback {
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            log.debug("surfaceChanged(): width=$width; height=$height")
            if (mResizeAllowed) {
                BackgroundThread.postGUI({
                    if (mResizeAllowed) {
                        requestResize(width, height)
                    } else {
                        mLastRequestedWidth = width
                        mLastRequestedHeight = height
                    }
                }, 500)
            } else {
                mLastRequestedWidth = width
                mLastRequestedHeight = height
            }
        }

        override fun surfaceCreated(holder: SurfaceHolder) {
            log.info("surfaceCreated()")
            synchronized(mSurfaceLocker) {
                mSurfaceCreated = true
            }
            // Nobody holds the page any more, and the new surface is black until something is drawn
            if (!dropUnfinishedPageTurn())
                session.draw()
        }

        override fun surfaceDestroyed(holder: SurfaceHolder) {
            log.info("surfaceDestroyed()")
            // Pages are drawn in other threads, and nothing may touch the surface after this method
            mAnimationThread.stopAnimationAndRun {
                synchronized(mSurfaceLocker) {
                    mSurfaceCreated = false
                    // A hardware canvas has a renderer that finishes the last frame in the render thread.
                    // This waits for it; otherwise it can crash the app when the surface is gone.
                    holder.surface.release()
                }
            }
        }
    }

    private inner class GestureListener : MyGestureDetector.MyOnGestureListener {
        // Read in the background too, where the pages of an animation are prepared
        @Volatile
        private var mmInScrollEvent = false
        private var mmLastDir = 0
        private var mmScrollSpeedX = 0f
        private var mmScrollSpeedY = 0f
        private var mmInBrightnessControl = false
        private var mmBeganAtEdge = false
        private var mmPauseAsked = false

        /** Swipes from the top or the bottom edge are meant for the system, and not for the page. */
        private fun isAtScreenEdge(e: MotionEvent): Boolean {
            val gestures = ViewCompat.getRootWindowInsets(this@ReaderView)
                ?.getInsets(WindowInsetsCompat.Type.systemGestures()) ?: Insets.NONE
            val least = (SCREEN_EDGE_DP * resources.displayMetrics.density).roundToInt()
            val at = IntArray(2)
            getLocationInWindow(at)
            val y = at[1] + e.y
            return y < max(gestures.top, least) || y >= rootView.height - max(gestures.bottom, least)
        }

        /** Only if the app is still there a moment later: the same swipe can also leave it. */
        private fun askForPause() {
            if (mmPauseAsked || mTTSIsActive || readerViewModel?.fullscreen != true)
                return
            mmPauseAsked = true
            postDelayed({
                if (hasWindowFocus() && isShown && session.isOpen)
                    readerViewModel?.paused?.value = true
            }, PAUSE_DELAY)
        }

        private fun isInAllowedArea(e: MotionEvent): Boolean {
            return (e.x >= mHorizDeadIndent && e.x < (this@ReaderView.width - mHorizDeadIndent)) &&
                    (e.y >= mVertDeadIndent && e.y < (this@ReaderView.height - mVertDeadIndent))
        }

        private fun isInBrightnessControlArea(e: MotionEvent): Boolean {
            when (mSensorBrightnessControlType) {
                BrightnessControlType.None ->
                    return false

                BrightnessControlType.LeftEdge -> {
                    val xLimit = this@ReaderView.width / 3
                    return (e.x >= mHorizDeadIndent && e.x < xLimit) &&
                            (e.y >= mVertDeadIndent && e.y < (this@ReaderView.height - mVertDeadIndent))
                }

                BrightnessControlType.RightEdge -> {
                    val xLimit = 2 * this@ReaderView.width / 3
                    return (e.x >= xLimit && e.x < this@ReaderView.width - mHorizDeadIndent) &&
                            (e.y >= mVertDeadIndent && e.y < (this@ReaderView.height - mVertDeadIndent))
                }
            }
        }

        private fun singleTapImpl(e: MotionEvent) {
            if (isInAllowedArea(e)) {
                if (session.selection.isBeginning) {
                    if (!mTextSelectionIsDraggingLeftHandle && !mTextSelectionIsDraggingRightHandle) {
                        session.selection.endAt(e, isWholeWords = true, isFinal = true)
                        mSelectionGestureCompleted = true
                    }
                } else {
                    val hasSelection = session.selection.isThere
                    // Call whether or not text is selected to force hide selection panel
                    clearSelection()
                    if (!hasSelection) {
                        // TODO: check link before executing action (or better in onLongPress()?)
                        val region = getActionNoByCoord(e.x.toInt(), e.y.toInt())
                        val action = getRegionAction(SettingsManager.PressOrTapType.NORMAL, region)
                        if (null != action)
                            processReaderAction(action)
                    }
                }
            }
        }

        // GestureDetector.OnDoubleTapListener
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            // Notified when a single-tap occurs.
            // Unlike OnGestureListener#onSingleTapUp(MotionEvent), this will only be called after
            // the detector is confident that the user's first tap is not followed by a second tap
            // leading to a double-tap gesture.
            log.debug("onSingleTapConfirmed(): e=$e")
            singleTapImpl(e)
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            // Notified when a double-tap occurs.
            // Triggered on the down event of second tap.
            if (!isInAllowedArea(e))
                return true
            log.debug("onDoubleTap(): e=$e")
            if (isDoubleTapForActionsAllowed) {
                val region = getActionNoByCoord(e.x.toInt(), e.y.toInt())
                val action = getRegionAction(SettingsManager.PressOrTapType.DOUBLE, region)
                if (null != action)
                    processReaderAction(action)
            } else if (isDoubleTapForSelectionStart) {
                processCommand(ReaderCommand.DCMD_TOGGLE_SELECTION_MODE, 0, null)
            }
            return true
        }

        override fun onDoubleTapEvent(e: MotionEvent): Boolean {
            // Notified when an event within a double-tap gesture occurs, including the down, move, and up events.
            return isInAllowedArea(e)
        }

        // GestureDetector.OnGestureListener
        override fun onDown(e: MotionEvent): Boolean {
            // Notified when a tap occurs with the down MotionEvent that triggered it.
            // This will be triggered immediately for every down event.
            // All other events should be preceded by this.
            // return false to ignore entire gesture

            mmBeganAtEdge = isAtScreenEdge(e)
            mmPauseAsked = false
            // Don't filter events by coordinates, since links processing will be broken
            if (session.selection.isBeginning) {
                if (!mTextSelectionIsDraggingLeftHandle && !mTextSelectionIsDraggingRightHandle) {
                    session.selection.from.x = e.x.toInt()
                    session.selection.from.y = e.y.toInt()
                    mSelectionGestureCompleted = false
                }
                mmInBrightnessControl = false
            } else {
                session.selection.current?.let {
                    if (it.isNotEmpty) {
                        mTextSelectionIsDraggingLeftHandle =
                            mTextSelectHandleLeftBounds.contains(e.x.toInt(), e.y.toInt())
                        mTextSelectionIsDraggingRightHandle =
                            mTextSelectHandleRightBounds.contains(e.x.toInt(), e.y.toInt())
                        if (mTextSelectionIsDraggingLeftHandle) {
                            mTextSelectionLeftHandleStartPos.x = it.startHandleWndPos.x
                            mTextSelectionLeftHandleStartPos.y = it.startHandleWndPos.y
                        } else if (mTextSelectionIsDraggingRightHandle) {
                            mTextSelectionRightHandleStartPos.x = it.endHandleWndPos.x
                            mTextSelectionRightHandleStartPos.y = it.endHandleWndPos.y
                        }
                    }
                    mmInBrightnessControl = false
                }
            }
            return true
        }

        override fun onUp(e: MotionEvent): Boolean {
            if (session.selection.isBeginning) {
                if (!mTextSelectionIsDraggingLeftHandle && !mTextSelectionIsDraggingRightHandle) {
                    if (!mSelectionGestureCompleted) {
                        session.selection.endAt(e, isWholeWords = true, isFinal = true)
                        mSelectionGestureCompleted = true
                        session.selection.isBeginning = false
                        return true
                    }
                }
            }
            if (mmInBrightnessControl) {
                stopBrightnessControl(e.x.toInt(), e.y.toInt())
                mmInBrightnessControl = false
                return true
            }
            if (isAnimationAllowed || !session.images.isPageMode) {
                if (mmInScrollEvent) {
                    mmInScrollEvent = false
                    synchronized(mAnimationLocker) {
                        if (null != mCurrentAnimation) {
                            if (mCurrentAnimation is ScrollAnimation) {
                                val offset = mCurrentAnimation!!.position
                                mCurrentAnimation = null
                                processCommand(ReaderCommand.DCMD_SCROLL_BY, offset, null)
                            } else {
                                val forward = abs(mCurrentAnimation!!.position) > session.images.width / 2
                                //log.d("onUp(): forward=$forward");
                                letPageTurn(forward, RELEASED_SPEED)
                            }
                        }
                    }
                }
            } else {
                if (mmInScrollEvent) {
                    mmInScrollEvent = false
                    turnPageAtOnce(mmLastDir)
                }
            }
            return true
        }

        /** The finger is gone: the page goes the rest of the way by itself. With the lock of the animation. */
        private fun letPageTurn(forward: Boolean, speed: Float, acceleration: Float = 0f) {
            mAnimationThread.startAnimation(mCurrentAnimation!!, forward, speed, acceleration) {
                synchronized(mAnimationLocker) {
                    val animation = mCurrentAnimation
                    // Nothing is drawn as long as there is one
                    mCurrentAnimation = null
                    if (!forward) {
                        if (session.selection.isThere)
                            session.draw()
                    } else if (animation != null) {
                        if (session.images.isPageMode)
                            turnPageAtOnce(animation.direction)
                        else
                            session.run(ReaderCommand.DCMD_SCROLL_BY, animation.position)
                    }
                }
            }
        }

        private fun turnPageAtOnce(dir: Int) =
            session.run(if (dir > 0) ReaderCommand.DCMD_PAGEDOWN else ReaderCommand.DCMD_PAGEUP, 1)

        private fun TextSelection.endAt(e: MotionEvent, isWholeWords: Boolean, isFinal: Boolean) {
            to.x = e.x.toInt()
            to.y = e.y.toInt()
            update(isWholeWords, isFinal)
        }

        /**
         * Lets the page follow the finger. With the lock of the animation.
         *
         * @param pageAt gives the picture of a page, or null
         * @return false if the finger has not moved far enough
         */
        private fun beginPageTurn(dX: Int, dY: Int, pageAt: (Int) -> PageImage?): Boolean {
            val page1 = pageAt(0) ?: return true
            val isPageMode = page1.position.pageMode != 0
            val distance = if (!isPageMode || mPageAnimationType == PageAnimationType.VertSlide) dY else dX
            if (abs(distance) < SENSORS_THRESHOLD)
                return false
            val dir = if (distance < 0) 1 else -1
            val page2 = pageAt(if (isPageMode) dir else dir * session.images.height) ?: return true
            if (page2.isCompatible(page1))
                mCurrentAnimation = if (isPageMode) newPageTurn(dir, page1, page2) else ScrollAnimation(dir, page1, page2)
            else
                log.error("page1 & page2 is not compatible!")
            return true
        }

        override fun onCancel(e: MotionEvent) {
            if (mmInBrightnessControl) {
                stopBrightnessControl(e.x.toInt(), e.y.toInt())
                mmInBrightnessControl = false
            }
            if (mmInScrollEvent) {
                mmInScrollEvent = false
                dropUnfinishedPageTurn()
            }
            if (mmBeganAtEdge && !session.selection.isBeginning && !session.selection.isThere)
                askForPause()
        }

        override fun onShowPress(e: MotionEvent) {
            // The user has performed a down MotionEvent and not performed a move or up yet.
            // This event is commonly used to provide visual feedback to the user to let them
            // know that their action has been recognized i.e. highlight an element.
            log.debug("onShowPress(): e=$e")
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            // Notified when a tap occurs with the up MotionEvent that triggered it.
            log.debug("onSingleTapUp(): e=$e")
            if (!isDoubleTapForActionsAllowed && !isDoubleTapForSelectionStart)
                singleTapImpl(e)
            return true
        }

        override fun onScroll(
            e1: MotionEvent?,
            e2: MotionEvent,
            distanceX: Float,
            distanceY: Float
        ): Boolean {
            // Notified when a scroll occurs with the initial on down MotionEvent and the current move MotionEvent.
            // The distance in x and y is also supplied for convenience.
            // e1: The first down motion event that started the scrolling.
            // e2: The move motion event that triggered the current onScroll. This value cannot be null.
            // distanceX: The distance along the X axis that has been scrolled since the last call to onScroll. This is NOT the distance between e1 and e2.
            // distanceY: The distance along the Y axis that has been scrolled since the last call to onScroll. This is NOT the distance between e1 and e2.
            //log.debug("onScroll(): e1=$e1")
            //log.debug("onScroll(): e2=$e2")
            //log.debug("onScroll(): distanceX=$distanceX; distanceY=$distanceY")
            if (null == e1)
                return true
            if (!isInAllowedArea(e1) || !isInAllowedArea(e2))
                return true
            val dX = (e2.x - e1.x).roundToInt()
            val dY = (e2.y - e1.y).roundToInt()
            if (session.selection.isThere) {
                if (mTextSelectionIsDraggingLeftHandle) {
                    session.selection.from.x = e2.x.toInt() + (mTextSelectionLeftHandleStartPos.x - e1.x).roundToInt()
                    session.selection.from.y = e2.y.toInt() - (e1.y - mTextSelectionLeftHandleStartPos.y + 3).roundToInt()
                    session.selection.update(mSelectionStickyWordBoundaries, isFinal = false)
                    return true
                } else if (mTextSelectionIsDraggingRightHandle) {
                    session.selection.to.x = e2.x.toInt() - (e1.x - mTextSelectionRightHandleStartPos.x).roundToInt()
                    session.selection.to.y = e2.y.toInt() - (e1.y - mTextSelectionRightHandleStartPos.y + 3).roundToInt()
                    session.selection.update(mSelectionStickyWordBoundaries, isFinal = false)
                    return true
                }
            }
            if (session.selection.isBeginning) {
                if (!mSelectionGestureCompleted) {
                    session.selection.endAt(e2, isWholeWords = true, isFinal = false)
                    return true
                }
            }
            if (mmBeganAtEdge) {
                if (abs(dY) > abs(dX))
                    askForPause()
                return true
            }
            val prevInBrightnessControl = mmInBrightnessControl
            if (!mmInBrightnessControl)
                mmInBrightnessControl =
                    isInBrightnessControlArea(e1) &&
                            isInBrightnessControlArea(e2) &&
                            abs(dY) > 2 * abs(dX)
            if (mmInBrightnessControl) {
                if (!prevInBrightnessControl)
                    startBrightnessControl(e2.x.toInt(), e2.y.toInt())
                else
                    updateBrightnessControl(e2.x.toInt(), e2.y.toInt())
                return true
            }
            if (isAnimationAllowed || !session.images.isPageMode) {
                if (!mmInScrollEvent) {
                    mmScrollSpeedX = RELEASED_SPEED
                    mmScrollSpeedY = RELEASED_SPEED
                    mmInScrollEvent = true
                }
                if (isAnimationInProgress) {
                    log.debug("onScroll(): animation thread in progress...")
                    return true
                }
                // How fast the finger is, by its last few places
                if (e2.historySize > 1) {
                    val before = min(2, e2.historySize - 1)
                    val time = e2.eventTime - e2.getHistoricalEventTime(before)
                    mmScrollSpeedX = PageMotion.speedOf(e2.x - e2.getHistoricalX(before), time)
                    mmScrollSpeedY = PageMotion.speedOf(e2.y - e2.getHistoricalY(before), time)
                } else {
                    val time = e2.eventTime - e1.eventTime
                    mmScrollSpeedX = PageMotion.speedOf(dX.toFloat(), time)
                    mmScrollSpeedY = PageMotion.speedOf(dY.toFloat(), time)
                }
                val vertPageShift = mPageAnimationType == PageAnimationType.VertSlide
                synchronized(mAnimationLocker) {
                    if (null == mCurrentAnimation) {
                        // Pages that were drawn already can be turned at once
                        if (!beginPageTurn(dX, dY, session.images::ready))
                            return true
                        if (null == mCurrentAnimation) {
                            BackgroundThread.postBackground {
                                synchronized(mAnimationLocker) {
                                    // When the finger is gone by now, nothing would ever end this animation
                                    if (null == mCurrentAnimation && mmInScrollEvent)
                                        beginPageTurn(dX, dY, session.images::prepare)
                                }
                            }
                        }
                    } else {
                        mCurrentAnimation?.follow(dX, dY)
                        drawOnSurfaceUsingCallback { c -> mCurrentAnimation?.renderFrame(c) }
                        // Save this direction for onFling() method
                        mmLastDir = if (session.images.isPageMode) {
                            if (vertPageShift)
                                if (distanceY > 0) 1 else -1
                            else
                                if (distanceX > 0) 1 else -1
                        } else
                            if (distanceY > 0) 1 else -1
                    }
                }
            } else {
                // TODO: filter small offset (test dX, dY)
                if (null != session.images.current) {
                    // Save this direction for onFling() method
                    if (session.images.isPageMode) {
                        if (abs(dX) < abs(3 * dY)) {
                            // filter non horizontal scroll
                            return true
                        }
                        mmLastDir = if (distanceX > 0) 1 else -1
                    } else {
                        if (abs(dY) < abs(3 * dX)) {
                            // filter non vertical scroll
                            return true
                        }
                        mmLastDir = if (distanceY > 0) 1 else -1
                    }
                    mmInScrollEvent = true
                }
            }
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            // Notified when a long press occurs with the initial on down MotionEvent that trigged it.
            //log.debug("onLongPress(): e=$e")
            // Examine current page at event coordinates for links, images or bookmarks
            val x: Int = e.x.toInt()
            val y: Int = e.y.toInt()
            BackgroundThread.postEngineTask(object : EngineTask() {
                private var mmmLink: String? = null
                private var mmmImage: Bitmap? = null
                private var mmmBookmark: Bookmark? = null

                override fun work() {
                    session.document.getEmbeddedImage(x, y, BitmapAllocator())?.let {
                        mmmImage = it.bitmap
                        return
                    }
                    val link = session.document.checkLink(x, y, mDPI / 10)
                    if (link != null) {
                        mmmLink = link
                        return
                    }
                    val bookmark = session.document.checkBookmark(x, y)
                    if (bookmark != null && bookmark.type != Bookmark.TYPE_POSITION)
                        mmmBookmark = bookmark
                }

                override fun done() {
                    var completed = false
                    if (null != mmmImage) {
                        startImageViewer(mmmImage!!)
                        completed = true
                    } else if (null != mmmBookmark) {
                        mmmBookmark?.let {
                            editBookmark(it)
                            completed = true
                        }
                    } else if (null != mmmLink) {
                        mmmLink?.let { link ->
                            if (link.startsWith("#")) {
                                log.debug("go to $link")
                                session.followLink(link) { from ->
                                    from?.let { readerViewModel?.focusBookmark(it, returnToPage = true) }
                                }
                                completed = true
                            } else {
                                // Follow external link
                                if (link.startsWith("http://") || link.startsWith("https://")) {
                                    host.navigation.openUrl(link)
                                    completed = true
                                }
                            }
                        }
                    } else {
                        if (isInAllowedArea(e)) {
                            if (mIsLongTapForActionsAllowed) {
                                val region = getActionNoByCoord(e.x.toInt(), e.y.toInt())
                                val action =
                                    getRegionAction(SettingsManager.PressOrTapType.LONG, region)
                                if (null != action)
                                    processReaderAction(action)
                                completed = true
                            } else if (mIsLongTapForSelectionStart && session.isOpen) {
                                session.selection.selectWord(x, y)
                                mSelectionGestureCompleted = true
                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
                                    // On Android 8.1+ haptic feedback performed in updateSelection()
                                    completed = true
                                }
                            }
                        }
                    }
                    if (completed)
                        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                }

                override fun fail(e: Exception) {
                    log.error("examine page failed: $e")
                }
            })
        }

        /** @param found on the page, a copy */
        private fun editBookmark(found: Bookmark) {
            val book = session.book ?: return
            val edited = (0 until book.bookmarkCount).map(book::getBookmark).lastOrNull(found::equalUniqueKey)
                ?: found.also(book::addBookmark)
            val before = Bookmark(edited)
            host.navigation.editBookmark(edited, false, object : BookmarkEditActionsListener {
                override fun onAddBookmark(bookmark: Bookmark) {
                    if (before != edited)
                        session.bookmarksHaveChanged()
                }

                override fun onRemoveBookmark(bookmark: Bookmark) = session.removeBookmark(bookmark)
            })
        }

        override fun onFling(
            e1: MotionEvent?,
            e2: MotionEvent,
            velocityX: Float,
            velocityY: Float
        ): Boolean {
            // Notified of a fling event when it occurs with the initial on down MotionEvent and the matching up MotionEvent.
            // The calculated velocity is supplied along the x and y axis in pixels per second.
            //log.debug("onFling(): e1=$e1")
            //log.debug("onFling(): e2=$e2")
            //log.debug("onFling(): velocityX=$velocityX; velocityY=$velocityY")
            if (session.selection.isBeginning && !mSelectionGestureCompleted) {
                return true
            }
            if (isAnimationAllowed || !session.images.isPageMode) {
                if (mmInScrollEvent) {
                    mmInScrollEvent = false
                    synchronized(mAnimationLocker) {
                        if (null != mCurrentAnimation) {
                            val forward = mmLastDir == mCurrentAnimation!!.direction
                            if (session.images.isPageMode) {
                                val speed = if (mPageAnimationType == PageAnimationType.VertSlide) mmScrollSpeedY else mmScrollSpeedX
                                letPageTurn(forward, max(speed, SLOWEST_TURN))
                            }
                            else
                                letPageTurn(forward, max(mmScrollSpeedY, SLOWEST_SCROLL), SCROLL_ACCELERATION)
                        }
                    }
                }
            } else {
                if (mmInScrollEvent) {
                    mmInScrollEvent = false
                    turnPageAtOnce(mmLastDir)
                }
            }
            return true
        }
    } // class GestureListener

    /**
     * Opens a book. If another one is being opened, that is given up.
     *
     * @see ReaderSession.load
     */
    fun loadBook(
        address: BookAddress,
        bookId: Long? = null,
        onAnotherBook: () -> Unit = {},
        onDone: () -> Unit = {},
        onFailed: (Exception) -> Unit = {}
    ) = session.load(address, bookId, onAnotherBook, onDone, onFailed)

    private fun showProgress(progress: ReaderProgress?) {
        if (progress == null) {
            host.messages.hideProgress()
            return
        }
        val task = when (progress.step) {
            ReaderProgress.Step.LOADING -> Res.string.progress_task_loading
            ReaderProgress.Step.FORMATTING -> Res.string.progress_task_formatting
        }
        host.messages.showProgress(textOf(task), progress, session.book)
    }

    private fun startBrightnessControl(x: Int, y: Int) {
        mCurrentBrightnessValue = host.device.brightness
        mCurrentBrightnessPrevYPos = y
        mUpdateBrightnessControlPrevYPos = y
    }

    private fun updateBrightnessControl(x: Int, y: Int) {
        if (mCurrentBrightnessPrevYPos > -1) {
            val ydiff = abs(mUpdateBrightnessControlPrevYPos - y)
            mUpdateBrightnessControlPrevYPos = y
            if (ydiff < SENSORS_THRESHOLD)
                return
            val base = if (mCurrentBrightnessValue < 30) 15 + 3 * mCurrentBrightnessValue else 100
            val pdiff = base * (mCurrentBrightnessPrevYPos - y) / this@ReaderView.height
            var newValue = mCurrentBrightnessValue + pdiff
            if (newValue < 0) {
                newValue = 0
                mBrightnessIndicatorHandle.removeCallbacks(mBrightnessResetRunnable)
                mBrightnessIndicatorHandle.postDelayed(
                    mBrightnessResetRunnable,
                    BRIGHTNESS_RESET_TIME
                )
            } else {
                if (newValue > 100)
                    newValue = 100
                mBrightnessIndicatorHandle.removeCallbacks(mBrightnessResetRunnable)
            }
            if (newValue != mCurrentBrightnessValue) {
                mCurrentBrightnessValue = newValue
                host.device.brightness = mCurrentBrightnessValue
                mCurrentBrightnessPrevYPos = y
                showBrightnessIndicator()
            }
        }
    }

    private fun stopBrightnessControl(x: Int, y: Int) {
        if (mCurrentBrightnessPrevYPos > -1) {
            //updateBrightnessControl(x, y)
            mBrightnessIndicatorHandle.removeCallbacks(mBrightnessResetRunnable)
            host.settings.setSetting(
                PropNames.App.SCREEN_BACKLIGHT,
                mCurrentBrightnessValue,
                false
            )
            mCurrentBrightnessPrevYPos = -1
            mCurrentBrightnessValue = -1
        }
        readerViewModel?.brightnessState?.value = readerViewModel?.brightnessState?.value?.copy(visible = false)
            ?: ReaderViewModel.BrightnessUiState()
    }

    private fun showBrightnessIndicator() {
        mBrightnessIndicatorHandle.removeCallbacks(mBrightnessHideRunnable)
        val value = mCurrentBrightnessValue
        readerViewModel?.brightnessState?.value = ReaderViewModel.BrightnessUiState(
            level = if (value >= 0) value else -1,
            visible = true,
            isLeftEdge = mSensorBrightnessControlType == BrightnessControlType.RightEdge
        )
        mBrightnessIndicatorHandle.postDelayed(mBrightnessHideRunnable, BRIGHTNESS_SHOW_TIME)
    }

    private fun startImageViewer(image: Bitmap) {
        mImageViewer?.close()
        // Pages can be drawn again, and both together may need a lot of memory
        session.images.clear()
        mImageViewer = ImageViewer(this, image, session.book?.title, session.book?.id).apply {
            onCloseListener = object : OnCloseListener {
                override fun onClose() {
                    mImageViewer = null
                    readerViewModel?.closeImageViewer?.value = null
                    session.draw()
                }
            }
        }
        readerViewModel?.closeImageViewer?.value = { closeImageViewer() }
        session.draw()
    }

    private fun closeImageViewer() {
        if (null != mImageViewer) {
            mImageViewer?.close()
            mImageViewer = null
        }
    }

    private fun setup() {
        mDPI = Utils.DPI
        mGestureDetector = MyGestureDetector(context, mGestureListener)
        mGestureDetector.setIsLongpressEnabled(true)
        holder.setSizeFromLayout()
        holder.addCallback(SurfaceCallback())
        isFocusable = true
        isFocusableInTouchMode = true
        mAnimationThread = AnimationThread(this@ReaderView.holder).apply {
            setOnStopCallback {
                log.debug("animation stopped.")
                synchronized(mAnimationLocker) {
                    mCurrentAnimation = null
                }
            }
            start()
        }
        updateTextSelectHandleAssets()
        session.selection.listener = SelectionListener()
        session.start(ReaderSession.MIN_SIZE, ReaderSession.MIN_SIZE, decimalSeparator)
        mScope.launch { session.state.map { it.progress }.distinctUntilChanged().drop(1).collect(::showProgress) }
        mBrightnessHideRunnable = Runnable {
            readerViewModel?.brightnessState?.value = readerViewModel?.brightnessState?.value?.copy(visible = false)
                ?: ReaderViewModel.BrightnessUiState()
        }
        registerBatteryReceiver()
        // Setting up some default properties
        mPageAnimationType = PageAnimationType.Paper
        mHorizDeadIndent = 0
        mVertDeadIndent = 0
    }

    private val decimalSeparator get() = DecimalFormatSymbols(SettingsManager.activeLang.locale).decimalSeparator

    /** What the session shows its pages on. */
    private inner class Surface : PageSurface {
        override val width get() = this@ReaderView.width
        override val height get() = this@ReaderView.height
        override val isInFront get() = hasWindowFocus()
        override val isSteady get() = mResizeAllowed
        override val isTurning get() = isAnimationUsed

        override fun unlessTurning(work: () -> Unit): Boolean = synchronized(mAnimationLocker) {
            if (isAnimationUsed) return false
            work()
            true
        }

        override fun stopTurning() {
            dropPageTurn()
        }

        override fun drawInstead(): Boolean {
            val viewer = mImageViewer ?: return false
            drawOnSurfaceUsingCallback(viewer::draw)
            return true
        }

        override fun show(images: PageImages) {
            updateTextSelectHandleBounds()
            drawOnSurface()
        }
    }

    /** What the engine writes on pages. */
    private object SessionTexts : ReaderSession.Texts {
        override val noBookTitle get() = textOf(Res.string.there_is_no_open_book)
        override val noBookText get() = textOf(Res.string.app_welcome_message)
        override val errorTitle get() = textOf(Res.string.error)
        override fun errorText(address: String) = textOf(Res.string.error_while_opening, address)
        override val pagesLeftInChapter get() = textOf(Res.string.status_bar_chapter_left_format, "%d")
    }

    /** The one of the app, as soon as there is one. */
    private inner class Library : LibraryAccess {
        override fun withLibrary(action: (LibraryDatabase) -> Unit) =
            this@ReaderView.library.withLibrary(action)
    }

    private inner class SelectionListener : TextSelection.Listener {
        override fun onChanged(selection: Selection?, hasNewText: Boolean, isFinal: Boolean) {
            if (selection != null) {
                updateTextSelectHandleBounds()
                if (hasNewText && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1)
                    performHapticFeedback(HapticFeedbackConstants.TEXT_HANDLE_MOVE)
            }
            if (isFinal)
                showSelectionPanel(selection != null)
        }

        override fun onCleared() {
            synchronized(mSystemGestureExclusionRects) {
                mSystemGestureExclusionRects.clear()
            }
            updateSystemGestureExclusionRects()
            mTextSelectionIsDraggingLeftHandle = false
            mTextSelectionIsDraggingRightHandle = false
            showSelectionPanel(false)
        }
    }

    private fun clearSelection() = session.selection.clear()

    @SuppressLint("ResourceType")
    private fun updateTextSelectHandleAssets() {
        val attrs = context.obtainStyledAttributes(
            intArrayOf(
                android.R.attr.textSelectHandleLeft,
                android.R.attr.textSelectHandleRight,
                android.R.attr.textColorHighlight
            )
        )
        val color = attrs.getColor(2, Color.BLUE)
        var drawable = attrs.getDrawable(0)
        if (null != drawable) {
            mTextSelectHandleLeftPadding.set(AndroidUtils.scanDrawableForVisibleArea(drawable))
            drawable = DrawableCompat.wrap(drawable)
            DrawableCompat.setTint(drawable, color)
            mTextSelectHandleLeftBounds.set(0, 0, drawable.intrinsicWidth, drawable.intrinsicHeight)
            mTextSelectHandleLeftDrawable = drawable
        }
        drawable = attrs.getDrawable(1)
        attrs.recycle()
        if (null != drawable) {
            drawable = DrawableCompat.wrap(drawable)
            mTextSelectHandleRightPadding.set(AndroidUtils.scanDrawableForVisibleArea(drawable))
            DrawableCompat.setTint(drawable, color)
            mTextSelectHandleRightBounds.set(
                0,
                0,
                drawable.intrinsicWidth,
                drawable.intrinsicHeight
            )
            mTextSelectHandleRightDrawable = drawable
        }
    }

    private fun updateTextSelectHandleBounds() {
        session.selection.current?.let { it ->
            if (it.isNotEmpty) {
                val leftHandleWidth = mTextSelectHandleLeftBounds.width()
                val leftHandleHeight = mTextSelectHandleLeftBounds.height()
                val rightHandleWidth = mTextSelectHandleRightBounds.width()
                val rightHandleHeight = mTextSelectHandleRightBounds.height()
                mTextSelectHandleLeftBounds.set(
                    it.startHandleWndPos.x - mTextSelectHandleLeftPadding.right,
                    it.startHandleWndPos.y + mTextSelectHandleLeftPadding.top,
                    it.startHandleWndPos.x + leftHandleWidth - mTextSelectHandleLeftPadding.right,
                    it.startHandleWndPos.y + leftHandleHeight - mTextSelectHandleLeftPadding.top
                )
                mTextSelectHandleRightBounds.set(
                    it.endHandleWndPos.x - mTextSelectHandleRightPadding.left,
                    it.endHandleWndPos.y + mTextSelectHandleRightPadding.top,
                    it.endHandleWndPos.x - mTextSelectHandleRightPadding.left + rightHandleWidth,
                    it.endHandleWndPos.y + rightHandleHeight - mTextSelectHandleRightPadding.top
                )
                mTextSelectHandleLeftDrawable?.bounds = mTextSelectHandleLeftBounds
                mTextSelectHandleRightDrawable?.bounds = mTextSelectHandleRightBounds
                synchronized(mSystemGestureExclusionRects) {
                    while (mSystemGestureExclusionRects.size < 2) {
                        mSystemGestureExclusionRects.add(Rect())
                    }
                    mSystemGestureExclusionRects[0].set(mTextSelectHandleLeftBounds)
                    mSystemGestureExclusionRects[1].set(mTextSelectHandleRightBounds)
                }
                updateSystemGestureExclusionRects()
            }
        }
    }

    private fun updateSystemGestureExclusionRects() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            BackgroundThread.executeGUI { requestLayout() }
        }
    }

    /** Where the user is now. Waits for the engine. */
    fun snapshotCurrentPositionStartPos(persist: Boolean = false): String? = session.placeNow(isSaved = persist)

    fun restorePosition(startPos: String?) = session.goTo(startPos)

    fun getUserBookmarksSnapshot(): List<Bookmark> = session.bookmarks()

    fun replaceUserBookmarks(bookmarks: List<Bookmark>) = session.setBookmarks(bookmarks)

    fun openBookmark(bookmark: Bookmark) = session.goTo(bookmark.startPos, isBackPossible = true)

    fun goBackFromBookmark() = session.goThroughHistory(isBack = true)

    fun jumpToPage(pageNo: Int, onComplete: (() -> Unit)? = null) {
        BackgroundThread.ensureGUI()
        forceResizeForNavigation()
        goToPage(pageNo, onComplete)
    }

    fun goToPreviousPage(onComplete: (() -> Unit)? = null) {
        BackgroundThread.ensureGUI()
        forceResizeForNavigation()
        processCommand(ReaderCommand.DCMD_PAGEUP, 1, onComplete)
    }

    fun goToNextPage(onComplete: (() -> Unit)? = null) {
        BackgroundThread.ensureGUI()
        forceResizeForNavigation()
        processCommand(ReaderCommand.DCMD_PAGEDOWN, 1, onComplete)
    }

    fun goToPreviousChapter(onComplete: (() -> Unit)? = null) {
        BackgroundThread.ensureGUI()
        forceResizeForNavigation()
        processCommand(ReaderCommand.DCMD_MOVE_BY_CHAPTER, -1, onComplete)
    }

    fun goToNextChapter(onComplete: (() -> Unit)? = null) {
        BackgroundThread.ensureGUI()
        forceResizeForNavigation()
        processCommand(ReaderCommand.DCMD_MOVE_BY_CHAPTER, 1, onComplete)
    }

    fun forceResizeForNavigation() {
        if (!mResizeAllowed) {
            enableResizeEvents(true)
        }
    }

    fun currentPageNumber(): Int = session.images.current?.position?.pageNo?.plus(1) ?: -1

    fun pageCount(): Int = session.images.current?.position?.pageCount ?: -1

    fun getBookInfo(): BookInfo? = session.book

    /** A copy of the book as it is read now. */
    fun getBookInfoAtCurrentPage(): BookInfo? = session.bookAtPage()

    fun getTocSnapshot(): DocumentTOCItem? = session.contentsNow()

    fun ttsState(): ReaderTtsUiState {
        BackgroundThread.ensureGUI()
        return mReaderTtsBridge.getSnapshot()
    }

    fun ttsPlayPauseFromUi() {
        ttsPlayPause()
    }

    fun ttsPlayPause() {
        BackgroundThread.ensureGUI()
        mReaderTtsBridge.playPause()
    }

    fun ttsPreviousSentence() {
        BackgroundThread.ensureGUI()
        mReaderTtsBridge.prevSentence()
    }

    fun ttsNextSentence() {
        BackgroundThread.ensureGUI()
        mReaderTtsBridge.nextSentence()
    }

    fun ttsSetVolume(volume: Int) {
        BackgroundThread.ensureGUI()
        mReaderTtsBridge.setVolume(volume)
    }

    fun ttsSetSpeechRate(speechRate: Float) {
        BackgroundThread.ensureGUI()
        mReaderTtsBridge.setSpeechRate(speechRate)
    }

    fun ttsStopAndClose() {
        BackgroundThread.ensureGUI()
        mReaderTtsBridge.stopAndClose()
    }

    fun openTtsOptions() {
        BackgroundThread.ensureGUI()
        mReaderTtsBridge.openOptions()
    }

    /** Tells where the page begins in the window: only there it can be cut off by the edges of the screen. */
    fun setPositionInWindow(left: Int, top: Int) {
        if (mLeftInWindow == left && mTopInWindow == top)
            return
        mLeftInWindow = left
        mTopInWindow = top
        updateScreenShape()
    }

    /** The colour of the ribbon in the status bar, which marks the open page. */
    fun setStatusAccentColor(color: Int) {
        if (mStatusAccentColor == color)
            return
        mStatusAccentColor = color
        session.setAccentColor(color)
    }

    private fun updateScreenShape() {
        if (!isAttachedToWindow)
            return
        val shape = ScreenShape.ofWindow(this).movedBy(mLeftInWindow, mTopInWindow)
        if (mScreenShape == shape)
            return
        mScreenShape = shape
        // Otherwise the page is about to get another size, and is drawn then
        session.setScreenShape(shape, isDrawn = session.images.width == width && session.images.height == height)
    }

    /**
     * Change settings.
     *
     * @param settings are new settings
     */
    fun updateSettings(settings: SRProperties) {
        log.verbose("updateSettings() $settings")
        BackgroundThread.ensureGUI()
        val changedProps = settings.diff(mSettings)
        if (changedProps.isEmpty)
            return
        var ttsVoiceChanges = false
        for (prop in changedProps) {
            onAppSettingChanged(prop.key.toString(), prop.value.toString())
            when (prop.key.toString()) {
                PropNames.App.TTS_USE_DOC_LANG,
                PropNames.App.TTS_FORCE_LANGUAGE,
                PropNames.App.TTS_VOICE ->
                    ttsVoiceChanges = true
            }
        }
        // make a deep copy
        mSettings = SRProperties(settings)
        session.setSettings(mSettings)
        if (mTTSIsActive && ttsVoiceChanges)
            setupTTSVoice()
    }

    private fun onAppSettingChanged(key: String, value: String) {
        if (key.startsWith(PropNames.App.TAP_ZONE_ACTIONS_TAP_BASE)) {
            var tapType = SettingsManager.PressOrTapType.NORMAL
            var tapZoneS = key.substring(PropNames.App.TAP_ZONE_ACTIONS_TAP_BASE.length)
            if (tapZoneS.startsWith("long.")) {
                tapType = SettingsManager.PressOrTapType.LONG
                tapZoneS = tapZoneS.substring(5)
            } else if (tapZoneS.startsWith("double.")) {
                tapType = SettingsManager.PressOrTapType.DOUBLE
                tapZoneS = tapZoneS.substring(7)
            }
            val tapZone = try {
                tapZoneS.toInt()
            } catch (e: Exception) {
                -1
            }
            if (tapZone in 0..8) {
                when (tapType) {
                    SettingsManager.PressOrTapType.NORMAL ->
                        mSingleTapActions[tapZone] = ReaderActionRegistry.findById(value)

                    SettingsManager.PressOrTapType.LONG ->
                        mLongTapActions[tapZone] = ReaderActionRegistry.findById(value)

                    SettingsManager.PressOrTapType.DOUBLE ->
                        mDoubleTapActions[tapZone] = ReaderActionRegistry.findById(value)
                }
            }
            return
        }
        if (key.startsWith(PropNames.App.KEY_ACTIONS_PRESS_BASE)) {
            var keyType = SettingsManager.PressOrTapType.NORMAL
            var keyCodeS = key.substring(PropNames.App.KEY_ACTIONS_PRESS_BASE.length)
            if (keyCodeS.startsWith("long.")) {
                keyType = SettingsManager.PressOrTapType.LONG
                keyCodeS = keyCodeS.substring(5)
            }
            val keyCode = try {
                keyCodeS.toInt()
            } catch (e: Exception) {
                -1
            }
            if (keyCode > 0) {
                when (keyType) {
                    SettingsManager.PressOrTapType.NORMAL ->
                        mKeySinglePressActions[keyCode] = ReaderActionRegistry.findById(value)

                    SettingsManager.PressOrTapType.LONG ->
                        mKeyLongPressActions[keyCode] = ReaderActionRegistry.findById(value)

                    else -> {}
                }
            }
            return
        }
        when (key) {
            PropNames.App.DOUBLE_TAP_ACTIONS -> isDoubleTapForActionsAllowed =
                Utils.parseBool(value)

            PropNames.App.DOUBLE_TAP_SELECTION -> isDoubleTapForSelectionStart =
                Utils.parseBool(value)

            PropNames.App.LONG_TAP_ACTIONS -> mIsLongTapForActionsAllowed =
                Utils.parseBool(value)

            PropNames.App.LONG_TAP_SELECTION -> mIsLongTapForSelectionStart =
                Utils.parseBool(value)

            PropNames.App.KEY_ACTIONS_ENABLE_VOLUME_KEYS -> mAllowVolumeKeys =
                Utils.parseBool(value)

            PropNames.App.KEY_ACTIONS_HANDLE_LONG_PRESS -> mHandleLongKeyPress =
                Utils.parseBool(value)

            PropNames.App.TOOLBAR_LOCATION -> {}

            PropNames.App.FULLSCREEN -> {
                // See also ReaderActivity.onAppSettingChanged()
                mFullscreen = Utils.parseBool(value, false)
            }

            PropNames.App.PAGE_ANIM_TYPE -> {
                mPageAnimationType = PageAnimationType.byOrdinal(Utils.parseInt(value, 0))
                mAnimationAllowed = mPageAnimationType != PageAnimationType.None
            }

            PropNames.App.FLICK_BACKLIGHT_CONTROL -> {
                mSensorBrightnessControlType =
                    BrightnessControlType.byOrdinal(Utils.parseInt(value, 0))
                if (BrightnessControlType.None == mSensorBrightnessControlType) {
                    // Reset screen brightness to the value corresponding to the system level
                    host.settings.setSetting(PropNames.App.SCREEN_BACKLIGHT, -1, true)
                }
            }

            PropNames.App.TTS_ENGINE -> {
                mTTSEngine = value
                if (mTTSIsActive) {
                    // Apply TTS engine if changed
                    mTTSControlServiceAccessor?.runWithService(
                        object : TTSControlServiceAccessor.Callback {
                            override fun run(ttsbinder: TTSControlBinder) {
                                ttsbinder.stop(null)
                                ttsbinder.initTTS(mTTSEngine, object : OnTTSCreatedListener {
                                    override fun onCreated() {
                                        log.info("TTS engine changed to $mTTSEngine")
                                    }

                                    override fun onFailed() {
                                        log.error("Failed to change TTS engine $mTTSEngine")
                                        stopTTSAndClosePanel()
                                    }

                                    override fun onTimedOut() {
                                        log.error("Failed to change TTS engine $mTTSEngine: timeout")
                                        stopTTSAndClosePanel()
                                    }
                                })
                            }
                        })
                }
            }

            PropNames.App.TTS_USE_DOC_LANG -> mTTSUseDocLang = Utils.parseBool(value)
            PropNames.App.TTS_FORCE_LANGUAGE -> mTTSForceLang = value
            PropNames.App.TTS_VOICE -> mTTSVoice = value
            PropNames.App.TTS_GOOGLE_END_OF_SENTENCE_ABBR -> {
                mTTSUseEndOfSentenceWorkaround = Utils.parseBool(value)
                if (mTTSIsActive) {
                    mTTSControlServiceAccessor?.runWithService(object :
                        TTSControlServiceAccessor.Callback {
                        override fun run(ttsbinder: TTSControlBinder) {
                            ttsbinder.setUseEndOfSentenceWorkaround(mTTSUseEndOfSentenceWorkaround)
                        }
                    })
                }
            }

            PropNames.App.TTS_USE_DICTIONARY -> {
                mTTSUseDictionary = Utils.parseBool(value)
                if (mTTSIsActive) {
                    mTTSControlServiceAccessor?.runWithService(object :
                        TTSControlServiceAccessor.Callback {
                        override fun run(ttsbinder: TTSControlBinder) {
                            ttsbinder.setUseDictionary(mTTSUseDictionary)
                        }
                    })
                }
            }

            PropNames.App.TTS_SPEED -> {
                mTTSSpeechRate = Utils.parseFloat(value, 1.0f, 0.3f, 3.5f)
                if (mTTSIsActive) {
                    mTTSControlServiceAccessor?.runWithService(
                        object : TTSControlServiceAccessor.Callback {
                            override fun run(ttsbinder: TTSControlBinder) {
                                ttsbinder.setSpeechRate(mTTSSpeechRate, null)
                            }
                        })
                }
            }

            PropNames.App.TTS_USE_IMMOBILITY_TIMEOUT -> {
                mTTSUseImmobilityTimeout = Utils.parseBool(value, false)
                if (mTTSIsActive) {
                    mTTSControlServiceAccessor?.runWithService(
                        object : TTSControlServiceAccessor.Callback {
                            override fun run(ttsbinder: TTSControlBinder) {
                                ttsbinder.setUseImmobilityTimeout(
                                    mTTSUseImmobilityTimeout,
                                    mTTSImmobilityTimeoutValue * 1000L
                                )
                            }
                        })
                }
            }

            PropNames.App.TTS_IMMOBILITY_TIMEOUT_VALUE -> {
                mTTSImmobilityTimeoutValue = Utils.parseInt(value, 180, 60, 3600)
                if (mTTSIsActive) {
                    mTTSControlServiceAccessor?.runWithService(
                        object : TTSControlServiceAccessor.Callback {
                            override fun run(ttsbinder: TTSControlBinder) {
                                ttsbinder.setUseImmobilityTimeout(
                                    mTTSUseImmobilityTimeout,
                                    mTTSImmobilityTimeoutValue * 1000L
                                )
                            }
                        })
                }
            }

            // TODO: implement other property changes
        }
    }

    fun updateReadingTimeInBookInfo() = session.updateReadingTime()

    /** @see ReaderSession.onBookEdited */
    fun applyEditedBookInfo(bookInfo: BookInfo, before: BookInfo?) = session.onBookEdited(before, bookInfo)

    /** @see ReaderSession.onSeriesChanged */
    fun applyChangedSeries(stored: BookInfo) = session.onSeriesChanged(stored)

    fun close() {
        BackgroundThread.ensureGUI()
        if (session.isOpen)
            closeImageViewer()
        session.close { mAnimationThread.stopAnimation() }
    }

    private fun animatePageTurn(dir: Int, onCompleteCallback: (() -> Unit)?) {
        BackgroundThread.ensureGUI()
        if (!session.isOpen)
            return
        if (isAnimationUsed) {
            log.debug("other animation already in progress!")
            return
        }
        BackgroundThread.postBackground {
            val page1 = preparePage(0) ?: return@postBackground
            val isPageMode = 0 != page1.position.pageMode
            val offset = if (isPageMode) dir else dir * session.images.height
            val page2 = preparePage(offset) ?: return@postBackground
            if (!page1.isCompatible(page2) || page2.position == page1.position) {
                log.error("there is no other page to turn to")
                return@postBackground
            }
            synchronized(mAnimationLocker) {
                val isVertical = !isPageMode || mPageAnimationType == PageAnimationType.VertSlide
                val animation = if (isPageMode) newPageTurn(dir, page1, page2) else ScrollAnimation(dir, page1, page2, abs(offset))
                mCurrentAnimation = animation
                val way = if (isVertical) page1.position.pageHeight else page1.position.pageWidth
                mAnimationThread.startAnimation(animation, true, way / TURN_TIME, 0f) {
                    synchronized(mAnimationLocker) {
                        mCurrentAnimation = null
                    }
                    if (isPageMode)
                        session.run(if (dir > 0) ReaderCommand.DCMD_PAGEDOWN else ReaderCommand.DCMD_PAGEUP, 1, onDone = onCompleteCallback ?: {})
                    else
                        session.run(ReaderCommand.DCMD_SCROLL_BY, offset, onDone = onCompleteCallback ?: {})
                }
            }
        }
    }

    private fun newPageTurn(dir: Int, page1: PageImage, page2: PageImage): AbstractAnimation = when (mPageAnimationType) {
        PageAnimationType.Paper -> NaturalPageFlipAnimation(dir, page1, page2, false)
        PageAnimationType.VertSlide -> PageVertFlipAnimation(dir, page1, page2)
        else -> PageFlipAnimation(dir, page1, page2)
    }

    private fun requestResize(width: Int, height: Int) {
        // On a hardware accelerated canvas it has to be drawn once more
        session.resize(width, height, onDrawn = ::drawOnSurface)
    }

    /** On the thread of the engine. */
    private fun preparePage(offset: Int): PageImage? {
        // Drawing another page takes away the pictures of one that is being turned
        if (isAnimationUsed) {
            log.error("no page can be drawn while one is being turned")
            return null
        }
        return session.images.prepare(offset)
    }

    /**
     * Lays a page back that was being turned by a finger. Nothing else is drawn while [mCurrentAnimation] is set.
     *
     * @return false if there is no such page, or if it is already turning by itself.
     */
    private fun dropUnfinishedPageTurn(): Boolean {
        if (!isAnimationUsed)
            return false
        synchronized(mAnimationLocker) {
            if (!isAnimationUsed || isAnimationInProgress)
                return false
            mCurrentAnimation = null
        }
        session.draw()
        return true
    }

    /** Ends a page turn at once. The one who does it draws the page. @return false if there was none */
    private fun dropPageTurn(): Boolean = synchronized(mAnimationLocker) {
        if (!isAnimationUsed) return false
        mAnimationThread.stopAnimation()
        mCurrentAnimation = null
        true
    }

    /** Draws the page, or the picture that is on top of it. */
    internal fun drawAgain() = session.draw()

    private fun drawOnSurface() = drawOnSurfaceUsingCallback(::drawPage)

    private fun drawPage(canvas: Canvas) = try {
        session.images.use { page ->
            if (page != null) {
                val bitmap = page.pixels.bitmap
                // The page is never stretched: until it is drawn in the new size, it is in the middle
                val shown = Rect(0, 0, min(canvas.width, bitmap.width), min(canvas.height, bitmap.height))
                val place = Rect(shown).apply { offset((canvas.width - width()) / 2, (canvas.height - height()) / 2) }
                if (place.width() != canvas.width || place.height() != canvas.height)
                    canvas.drawColor(session.backgroundColor)
                canvas.drawBitmap(bitmap, shown, place, null)
            } else {
                canvas.drawColor(session.backgroundColor)
            }
            if (session.selection.isThere) {
                for (handle in listOfNotNull(mTextSelectHandleLeftDrawable, mTextSelectHandleRightDrawable)) {
                    readerViewModel?.accentColor?.let { color -> DrawableCompat.setTint(handle, color) }
                    handle.draw(canvas)
                }
            }
        }
    } catch (e: Exception) {
        log.error("cannot draw the page", e)
    }

    private fun drawOnSurfaceUsingCallback(callback: (Canvas) -> Unit) {
        synchronized(mSurfaceLocker) {
            if (!mSurfaceCreated)
                return
            //log.verbose("drawOnSurfaceUsingCallback() - in thread ${Thread.currentThread().name}")
            val holder = holder
            if (holder != null) {
                var canvas: Canvas? = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    try {
                        canvas = holder.lockHardwareCanvas()
                    } catch (e: Exception) {
                        log.error("drawOnSurfaceUsingCallback() -> lockHardwareCanvas() failed: $e")
                    }
                }
                try {
                    if (canvas == null)
                        canvas = holder.lockCanvas(null)
                    //log.verbose("before callback(canvas) $canvas");
                    canvas?.let {
                        callback(it)
                    }
                } finally {
                    //log.verbose("exiting finally");
                    canvas?.let {
                        //log.verbose("before unlockCanvasAndPost");
                        holder.unlockCanvasAndPost(it)
                        //log.verbose("after unlockCanvasAndPost");
                    }
                }
            }
            //log.verbose("exiting drawOnSurfaceUsingCallback()");
        }
    }

    private fun setBatteryState(state: BatteryState, chargingConn: BatteryCharger, level: Int) {
        batteryState = state
        batteryChargeLevel = level
        session.setBattery(state, chargingConn, level)
    }

    fun onTimeTickReceived() = session.checkTime()

    /**
     * Handles the reader back action for legacy engine-owned overlays.
     *
     * @return true if the back event was processed, false otherwise.
     */
    fun onBackPressed(): Boolean {
        if (null != mImageViewer) {
            closeImageViewer()
            return true
        }
        if (mTTSIsActive) {
            stopTTSAndClosePanel()
            return true
        }
        // Remaining reader overlays are now Compose-owned; legacy back handling only dismisses
        // image viewer, TTS, and selection state here.
        if (session.selection.isBeginning || null != session.selection.current || mSelectionPanelActive) {
            clearSelection()
            return true
        }
        if (session.state.value.canGoBack) {
            session.goThroughHistory(isBack = true)
            return true
        }
        return false
    }

    fun onUiThemeOrLanguageChanged() {
        updateTextSelectHandleAssets()
        session.setDecimalSeparator(decimalSeparator)
    }

    fun selectSearchResult(searchResultItem: SearchResultItem) = session.showSearchResult(searchResultItem)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        log.debug("onSizeChanged(): w=$w, h=$h")
        super.onSizeChanged(w, h, oldw, oldh)
        updateScreenShape()
        if (mResizeAllowed) {
            BackgroundThread.postGUI({
                if (mResizeAllowed) {
                    requestResize(w, h)
                } else {
                    mLastRequestedWidth = w
                    mLastRequestedHeight = h
                }
            }, 500)
        } else {
            mLastRequestedWidth = w
            mLastRequestedHeight = h
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        if (visibility == VISIBLE) {
            // Whoever comes back wants to read
            readerViewModel?.paused?.value = false
            onReaderSurfaceBecameActive()
            registerBatteryReceiver()
        } else {
            onReaderSurfaceBecameInactive()
        }
        super.onWindowVisibilityChanged(visibility)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        if (hasWindowFocus) {
            onReaderSurfaceBecameActive()
            requestFocus()
            registerBatteryReceiver()
        } else {
            onReaderSurfaceBecameInactive()
        }
        super.onWindowFocusChanged(hasWindowFocus)
    }

    private fun onReaderSurfaceBecameActive() {
        session.clock.start()
        BackgroundThread.postGUI({ enableResizeEvents(true) }, 500)
    }

    private fun onReaderSurfaceBecameInactive() {
        session.clock.stop()
        enableResizeEvents(false)
        unregisterBatteryReceiver()
    }

    private fun registerBatteryReceiver() {
        if (mBatteryReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val stickyIntent = ContextCompat.registerReceiver(
            context,
            mBatteryReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        mBatteryReceiverRegistered = true
        stickyIntent?.let {
            mBatteryReceiver.onReceive(context, it)
        }
    }

    private fun unregisterBatteryReceiver() {
        if (!mBatteryReceiverRegistered) return
        try {
            context.unregisterReceiver(mBatteryReceiver)
        } catch (_: Exception) {
        } finally {
            mBatteryReceiverRegistered = false
        }
    }

    private fun updateBatteryStateFromIntent(level: Int, isCharging: Boolean, plugged: Int) {
        val state = when {
            level < 0 -> BatteryState.NoBattery
            isCharging -> BatteryState.Charging
            else -> BatteryState.Discharging
        }
        val charger = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> BatteryCharger.AC
            BatteryManager.BATTERY_PLUGGED_USB -> BatteryCharger.USB
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> BatteryCharger.Wireless
            else -> BatteryCharger.None
        }
        setBatteryState(state, charger, level)
        readerViewModel?.updateBatteryUiState(level, isCharging)
    }

    private fun pushBatteryStateToViewModel() {
        val level = if (batteryState == BatteryState.NoBattery && batteryChargeLevel == 0) {
            -1
        } else {
            batteryChargeLevel
        }
        readerViewModel?.updateBatteryUiState(
            level,
            batteryState == BatteryState.Charging
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateScreenShape()
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        updateScreenShape()
        return super.onApplyWindowInsets(insets)
    }

    override fun onDetachedFromWindow() {
        unregisterBatteryReceiver()
        super.onDetachedFromWindow()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            synchronized(mSystemGestureExclusionRects) {
                ViewCompat.setSystemGestureExclusionRects(this, mSystemGestureExclusionRects)
            }
        }
        super.onLayout(changed, left, top, right, bottom)
    }

    override fun onDraw(canvas: Canvas) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            synchronized(mSystemGestureExclusionRects) {
                ViewCompat.setSystemGestureExclusionRects(this, mSystemGestureExclusionRects)
            }
        }
        session.draw()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (mIsTouchScreenLocked)
            return true
        mImageViewer?.let { return it.onTouchEvent(event) }
        return mGestureDetector.onTouchEvent(event)
    }

    private fun isVolumeKey(keyCode: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN -> true

            else -> false
        }
    }

    @SuppressLint("GestureBackNavigation")
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (null == event)
            return false
        if (KeyEvent.KEYCODE_BACK == keyCode) {
            // We should not intercept KeyEvent.KEYCODE_BACK events
            // Just skip this; the Compose back handler resolves reader navigation.
            return super.onKeyUp(keyCode, event)
        }
        mImageViewer?.let { return it.onKeyDown(keyCode, event) }
        if (haveAnyOpenPopups)
            return false
        if (isVolumeKey(keyCode) && !mAllowVolumeKeys)
            return false
        val action = mKeySinglePressActions[keyCode]
        if (null != action) {
            if (mHandleLongKeyPress)
                event.startTracking()
            else if (event.repeatCount > 0)
                processReaderAction(action)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    @SuppressLint("GestureBackNavigation")
    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (null == event)
            return false
        if (KeyEvent.KEYCODE_BACK == keyCode) {
            // We should not intercept KeyEvent.KEYCODE_BACK events
            // Just skip this; the Compose back handler resolves reader navigation.
            return super.onKeyUp(keyCode, event)
        }
        mImageViewer?.let { return it.onKeyUp(keyCode, event) }
        if (haveAnyOpenPopups)
            return false
        if (isVolumeKey(keyCode) && !mAllowVolumeKeys)
            return false
        if (mHandleLongKeyPress) {
            if ((event.isTracking && !event.isCanceled)) {
                val action = mKeySinglePressActions[keyCode]
                if (null != action) {
                    processReaderAction(action)
                    return true
                }
            }
        } else {
            if (0 == event.repeatCount) {
                val action = mKeySinglePressActions[keyCode]
                if (null != action) {
                    processReaderAction(action)
                    return true
                }
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent?): Boolean {
        if (null == event)
            return false
        mImageViewer?.let { return false }
        if (haveAnyOpenPopups)
            return false
        if (isVolumeKey(keyCode) && !mAllowVolumeKeys)
            return false
        val action = mKeyLongPressActions[keyCode]
        if (null != action) {
            processReaderAction(action)
            return true
        }
        return false
    }

    private fun getActionNoByCoord(x: Int, y: Int): Int {
        var pos: Int = -1
        val ww = width - 2 * mHorizDeadIndent
        val hh = height - 2 * mVertDeadIndent
        val xx = x - mHorizDeadIndent
        val yy = y - mVertDeadIndent
        if (xx in 0 until ww && yy in 0 until hh) {
            pos = if (xx >= 0 && xx < ww / 3)
                0
            else if (xx >= ww / 3 && xx < 2 * ww / 3)
                1
            else
                2
            pos += if (yy >= 0 && yy < hh / 3)
                0
            else if (yy >= hh / 3 && yy < 2 * hh / 3)
                3
            else
                6
        }
        return pos
    }

    private fun getRegionAction(
        type: SettingsManager.PressOrTapType,
        regionNo: Int
    ): ReaderAction? {
        var action: ReaderAction? = null
        if (regionNo in 0..8) {
            action = when (type) {
                SettingsManager.PressOrTapType.NORMAL -> mSingleTapActions[regionNo]
                SettingsManager.PressOrTapType.LONG -> mLongTapActions[regionNo]
                SettingsManager.PressOrTapType.DOUBLE -> mDoubleTapActions[regionNo]
            }
        }
        return action
    }

    fun getTapZoneActionNames(): List<String> {
        return (0..8).map { zone ->
            val action = mSingleTapActions[zone]
            if (action != null) {
                textOf(action.nameResId)
            } else {
                textOf(Res.string.action_none)
            }
        }
    }

    internal fun processReaderAction(action: ReaderAction, onComplete: (() -> Unit)? = null) {
        BackgroundThread.ensureGUI()
        if (!action.isNone)
            processCommand(action.cmd, action.param, onComplete)
    }

    fun dispatchReaderAction(action: ReaderAction, onComplete: (() -> Unit)? = null) {
        BackgroundThread.ensureGUI()
        processReaderAction(action, onComplete)
    }

    private fun processCommand(cmd: ReaderCommand, param: Int, onComplete: (() -> Unit)?) {
        BackgroundThread.ensureGUI()
        log.info("process command " + cmd + if (param != 0) " ($param)" else " ")
        when (cmd) {
            ReaderCommand.DCMD_FILE_BROWSER_ROOT -> host.navigation.openLibrary(1)
            ReaderCommand.DCMD_ABOUT -> host.navigation.openAbout()
            ReaderCommand.DCMD_TOGGLE_AUTOSCROLL ->
                host.messages.showMessage(Res.string.autoscroll_not_yet_available)
            ReaderCommand.DCMD_AUTOSCROLL_SPEED_INCREASE ->
                host.messages.showMessage(Res.string.autoscroll_not_yet_available)
            ReaderCommand.DCMD_AUTOSCROLL_SPEED_DECREASE ->
                host.messages.showMessage(Res.string.autoscroll_not_yet_available)
            ReaderCommand.DCMD_SHOW_DICTIONARY -> {
                val selectedText = session.selection.current?.text
                if (!selectedText.isNullOrEmpty()) {
                    host.navigation.openDictionary(selectedText)
                } else {
                    host.messages.showMessage(Res.string.the_text_is_not_yet_selected)
                }
            }
            ReaderCommand.DCMD_OPEN_PREVIOUS_BOOK -> host.navigation.openLibrary(0)
            ReaderCommand.DCMD_BOOK_INFO -> session.book?.let {
                if (session.isOpen)
                    host.navigation.openBookInfo(it)
            }

            ReaderCommand.DCMD_USER_MANUAL -> host.navigation.openAbout()
            ReaderCommand.DCMD_TTS_PLAY -> startTTS()

            ReaderCommand.DCMD_TOGGLE_DOCUMENT_STYLES -> {
                if (session.isOpen)
                    session.toggleStylesOfBook()
            }

            ReaderCommand.DCMD_SHOW_HOME_SCREEN -> host.navigation.openLibrary(1)
            ReaderCommand.DCMD_TOGGLE_ORIENTATION -> toggleOrientationMode()
            ReaderCommand.DCMD_TOGGLE_FULLSCREEN,
            ReaderCommand.DCMD_TOGGLE_TITLEBAR -> host.device.isFullScreen = !host.device.isFullScreen
            ReaderCommand.DCMD_SHOW_POSITION_INFO_POPUP -> showPositionInfoPopup()
            ReaderCommand.DCMD_TOGGLE_SELECTION_MODE -> {
                if (session.isOpen) {
                    val hasSelection = session.selection.isThere
                    if (!hasSelection) {
                        session.selection.begin()
                        showSelectionPanel(false)
                    } else {
                        clearSelection()
                    }
                }
            }

            ReaderCommand.DCMD_START_SELECTION -> {
                if (session.isOpen) {
                    val hasSelection = session.selection.isThere
                    if (!hasSelection) {
                        session.selection.begin()
                        showSelectionPanel(false)
                    }
                }
            }

            ReaderCommand.DCMD_TOGGLE_TOUCH_SCREEN_LOCK -> {
                mIsTouchScreenLocked = !mIsTouchScreenLocked
                host.messages.showMessage(if (mIsTouchScreenLocked) Res.string.touch_screen_locked else Res.string.touch_screen_unlocked)
            }
            ReaderCommand.DCMD_LINK_BACK,
            ReaderCommand.DCMD_LINK_FORWARD ->
                session.goThroughHistory(isBack = cmd == ReaderCommand.DCMD_LINK_BACK)

            ReaderCommand.DCMD_ZOOM_OUT,
            ReaderCommand.DCMD_ZOOM_IN -> session.run(cmd, param, onDone = onComplete ?: {})

            ReaderCommand.DCMD_PAGEDOWN -> {
                if (session.isOpen) {
                    if (isAnimationAllowed && param == 1)
                        animatePageTurn(1, onComplete)
                    else
                        session.run(cmd, param, onDone = onComplete ?: {})
                }
            }

            ReaderCommand.DCMD_PAGEUP -> {
                if (session.isOpen) {
                    if (isAnimationAllowed && param == 1)
                        animatePageTurn(-1, onComplete)
                    else
                        session.run(cmd, param, onDone = onComplete ?: {})
                }
            }

            ReaderCommand.DCMD_MOVE_BY_CHAPTER,
            ReaderCommand.DCMD_BEGIN,
            ReaderCommand.DCMD_END,
            ReaderCommand.DCMD_SCROLL_BY,
            ReaderCommand.DCMD_GO_POS -> {
                if (session.isOpen)
                    session.run(cmd, param, onDone = onComplete ?: {})
            }

            ReaderCommand.DCMD_GO_PAGE -> {
                if (session.isOpen)
                    session.run(cmd, param, onDone = onComplete ?: {})
            }

            ReaderCommand.DCMD_OPEN_FILE -> host.navigation.openFileChooser()
            ReaderCommand.DCMD_RECENT_BOOKS_LIST -> host.navigation.openLibrary(0)
            ReaderCommand.DCMD_OPEN_LIBRARY -> host.navigation.openLibrary(1)
            ReaderCommand.DCMD_SEARCH -> {
                session.book?.let {
                    host.navigation.openSearch(it)
                }
            }

            ReaderCommand.DCMD_EXIT -> host.navigation.leaveReader()
            ReaderCommand.DCMD_BOOKMARKS -> showBookmarks()
            ReaderCommand.DCMD_NEW_BOOKMARK -> {
                if (session.isOpen) {
                    session.markPage()
                }
            }

            ReaderCommand.DCMD_SHOW_GO_PANEL -> showGoPanel()
            ReaderCommand.DCMD_SHOW_TOC -> showDocContents()
            ReaderCommand.DCMD_FILE_BROWSER -> host.navigation.openLibrary(1)
            ReaderCommand.DCMD_CURRENT_BOOK_DIRECTORY -> host.navigation.openLibrary(1)
            ReaderCommand.DCMD_OPTIONS_STYLE -> showStylePanel()
            ReaderCommand.DCMD_OPTIONS_DIALOG -> host.navigation.openSettings()
            ReaderCommand.DCMD_READER_MENU -> showReaderMenuPanel()
            ReaderCommand.DCMD_TOGGLE_DAY_NIGHT_MODE -> toggleDayNightMode()
            ReaderCommand.DCMD_BACKLIGHT_SET_DEFAULT -> resetScreenBacklightToSystemDefault()
            ReaderCommand.DCMD_SHOW_SYSTEM_BACKLIGHT_DIALOG ->
                host.messages.showMessage(Res.string.system_backlight_not_yet_available)
            ReaderCommand.DCMD_GOOGLEDRIVE_SYNC ->
                host.messages.showMessage(Res.string.sync_not_yet_available)
            else -> {}
        }
    }

    /**
     * Jump to specified page
     * @param page page number (starting from 1)
     */
    private fun goToPage(page: Int, onComplete: (() -> Unit)? = null) {
        BackgroundThread.ensureGUI()
        val currPageNo = currentPageNumber()
        when (page) {
            currPageNo -> return
            currPageNo + 1 -> processCommand(ReaderCommand.DCMD_PAGEDOWN, 1, onComplete)
            currPageNo - 1 -> processCommand(ReaderCommand.DCMD_PAGEUP, 1, onComplete)
            else -> processCommand(ReaderCommand.DCMD_GO_PAGE, page - 1, onComplete)
        }
    }

    private fun showPositionInfoPopup() {
        val pos = session.images.current?.position
        if (pos == null) {
            readerViewModel?.positionInfoMessage?.value = textOf(Res.string.position_information_unavailable)
            return
        }
        val pageNo = pos.pageNo + 1
        val pageCount = pos.pageCount
        val percent = NumberFormat.getPercentInstance(SettingsManager.activeLang.locale).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = 1
        }.format(pos.percent.toFloat() / 10000f)
        val chapter = session.state.value.chapter ?: ""
        val message = if (chapter.isNotEmpty()) {
            textOf(Res.string.reader_position_info_with_chapter, pageNo, pageCount, percent, chapter)
        } else {
            textOf(Res.string.reader_position_info, pageNo, pageCount, percent)
        }
        readerViewModel?.positionInfoMessage?.value = message
    }

    private fun toggleOrientationMode() {
        val currentOrdinal = mSettings.getInt(
            PropNames.App.SCREEN_ORIENTATION,
            SettingsManager.ScreenOrientation.SYSTEM_SENSOR.ordinal
        )
        val current = SettingsManager.ScreenOrientation.byOrdinal(currentOrdinal)
        val target = if (
            current == SettingsManager.ScreenOrientation.LANDSCAPE ||
            current == SettingsManager.ScreenOrientation.LANDSCAPE_REVERSE
        ) {
            SettingsManager.ScreenOrientation.PORTRAIT
        } else {
            SettingsManager.ScreenOrientation.LANDSCAPE
        }
        host.settings.setSetting(PropNames.App.SCREEN_ORIENTATION, target.ordinal, true)
        host.messages.showMessage(Res.string.screen_orientation_switched_to, textOf(target.nameResId))
    }

    private fun toggleDayNightMode() {
        val currentThemeCode = mSettings.getProperty(
            PropNames.App.THEME,
            SettingsManager.Theme.DAYNIGHT.name
        )
        val currentTheme = try {
            SettingsManager.Theme.valueOf(currentThemeCode)
        } catch (_: IllegalArgumentException) {
            SettingsManager.Theme.DAYNIGHT
        }
        val isSystemNightMode =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val targetTheme = when (currentTheme) {
            SettingsManager.Theme.DARK -> SettingsManager.Theme.LIGHT

            SettingsManager.Theme.LIGHT -> SettingsManager.Theme.DARK

            SettingsManager.Theme.DAYNIGHT ->
                if (isSystemNightMode) SettingsManager.Theme.LIGHT else SettingsManager.Theme.DARK
        }
        host.settings.setSetting(PropNames.App.THEME, targetTheme.name, true)
        val toastRes = if (targetTheme == SettingsManager.Theme.DARK)
            Res.string.theme_switched_to_dark
        else
            Res.string.theme_switched_to_light
        host.messages.showMessage(toastRes)
    }

    private fun resetScreenBacklightToSystemDefault() {
        host.settings.setSetting(PropNames.App.SCREEN_BACKLIGHT, -1, true)
        host.messages.showMessage(Res.string.backlight_reset_to_system_default)
    }

    /** On the main thread. */
    private fun animateScrollTo(sel: Selection) {
        if (!session.isOpen)
            return
        if (!isAnimationAllowed || dropPageTurn()) {
            session.goTo(sel)
            return
        }
        val newY = session.topFor(sel)
        BackgroundThread.postBackground {
            val height = session.images.height
            val page1 = preparePage(0) ?: return@postBackground session.goTo(sel)
            if (0 != page1.position.pageMode) {
                log.error("page view != scroll!")
                return@postBackground
            }
            val dY = newY - page1.position.y
            val dir = if (dY < 0) -1 else 1
            if (dY >= 0 && dY < height / 4) {
                // Not worth it, but there is other text to be marked
                session.redraw()
                return@postBackground
            }
            // Far away is reached without animation
            val page2 = if (abs(dY) >= 2 * height / 3) null else preparePage(dir * height)
            if (page2 == null || !page1.isCompatible(page2) || page2.position == page1.position) {
                session.goTo(sel)
                return@postBackground
            }
            synchronized(mAnimationLocker) {
                val animation = ScrollAnimation(dir, page1, page2, abs(dY))
                mCurrentAnimation = animation
                mAnimationThread.startAnimation(animation, true, height / SCROLL_TIME, 0f) {
                    synchronized(mAnimationLocker) {
                        mCurrentAnimation = null
                    }
                    session.run(ReaderCommand.DCMD_SCROLL_BY, dY)
                }
            }
        }
    }

    private fun showDocContents() {
        readerViewModel?.requestTocOpen()
    }

    private fun showGoPanel() {
        readerViewModel?.requestGoOpen()
    }

    private fun showBookmarks() {
        readerViewModel?.requestBookmarksOpen()
    }

    /** The settings with those of the open book, and its language. */
    fun stylePanelSnapshot(): Pair<SRProperties, String> =
        Pair(session.settingsOfBook(), session.book?.language ?: textOf(Res.string.unknown))

    fun applyStylePanelProperties(props: SRProperties) {
        BackgroundThread.ensureGUI()

        // Extract global style properties and persist them
        val globalProps = SRProperties()
        for (entry in props.entries) {
            val key = entry.key.toString()
            // Those of the open book are for the session
            if (!key.startsWith("app.per-doc.")) {
                globalProps.setProperty(key, entry.value.toString())
            }
        }

        if (!globalProps.isEmpty) {
            host.settings.putSettings(globalProps, true)
            // Nothing to do here if the activity has passed them on already
            updateSettings(SRProperties(mSettings).apply { setAll(globalProps) })
        }

        session.setSettingsOfBook(props)
    }

    private fun showStylePanel() {
        readerViewModel?.requestStyleOpen()
    }

    private fun showReaderMenuPanel() {
        readerViewModel?.requestMenuOpen()
    }

    private fun showSelectionPanel(active: Boolean) {
        if (!active) {
            mSelectionPanelActive = false
            readerViewModel?.selectionPanel?.value = ReaderViewModel.SelectionPanel.Closed
            return
        }
        readerViewModel?.selectionCallbacks?.value = ReaderViewModel.SelectionCallbacks(
            onCopyToClipboard = {
                session.selection.current?.let { sel ->
                    session.book?.let { bookInfo ->
                        sel.text?.takeIf { it.isNotEmpty() }?.let { text ->
                            host.device.copyQuote(bookInfo, text)
                        }
                    }
                }
            },
            onShare = {
                session.selection.current?.let { sel ->
                    session.book?.let { bookInfo ->
                        sel.text?.takeIf { it.isNotEmpty() }?.let { text ->
                            host.device.shareQuote(bookInfo, text)
                        }
                    }
                }
            },
            onNewBookmark = {
                session.bookmarkOfSelection()?.let { bookmark ->
                    host.navigation.editBookmark(bookmark, true, object : BookmarkEditActionsListener {
                        override fun onAddBookmark(bookmark: Bookmark) {
                            session.addBookmark(bookmark)
                        }

                        override fun onRemoveBookmark(bookmark: Bookmark) = Unit
                    })
                }
            },
            onDefine = {
                session.selection.current?.let { sel ->
                    sel.text?.takeIf { it.isNotEmpty() }?.let { text ->
                        host.navigation.openDefinition(text)
                    }
                }
            },
            onOpenDefinitionHistory = {
                readerViewModel?.requestDefinitionHistoryOpen()
            },
            onOpenDictionary = {
                session.selection.current?.let { sel ->
                    sel.text?.takeIf { it.isNotEmpty() }?.let { text ->
                        host.navigation.openDictionary(text)
                    }
                }
            },
            onStickToWordBoundary = { value ->
                mSelectionStickyWordBoundaries = value
                readerViewModel?.selectionWholeWords?.value = value
            },
            getText = { session.selection.current?.text },
            onClose = { clearSelection() }
        )
        session.selection.current?.let {
            val height = session.images.height.coerceAtLeast(1).toFloat()
            readerViewModel?.selectionExtent?.value = it.startHandleWndPos.y / height to it.endHandleWndPos.y / height
        }
        readerViewModel?.selectionPanel?.value = ReaderViewModel.SelectionPanel.Open
        mSelectionPanelActive = true
    }

    private fun showTTSPanel() {
        readerViewModel?.requestTtsOpen()
        mTTSPanelVisible = true
    }

    private fun startTTSControlService() {
        if (null == mTTSControlServiceAccessor)
            mTTSControlServiceAccessor = TTSControlServiceAccessor(context)
        mReaderTtsLifecycle.startControlService(session.book)
    }

    private fun startTTS() {
        if (!session.isOpen)
            return
        BackgroundThread.executeGUI {
            host.messages.showMessage(Res.string.initializing_TTS_)
            host.device.lockOrientation()
            host.device.askForNotifications()
        }
        startTTSControlService()
        mTTSControlServiceAccessor?.bind(object : TTSControlServiceAccessor.Callback {
            override fun run(ttsbinder: TTSControlBinder) {
                ttsbinder.initTTS(mTTSEngine, object : OnTTSCreatedListener {
                    override fun onCreated() {
                        BackgroundThread.postGUI {
                            session.setScrolled(true)
                            showTTSPanel()
                        }
                        session.run(ReaderCommand.DCMD_SELECT_FIRST_SENTENCE, ReaderCommand.DCMD_SELECT_FLAG_DONT_CHANGE_POS, isDrawn = false) {
                            BackgroundThread.postBackground {
                                mTTSSelection = session.document.getSelection()
                                mTTSSelection?.let {
                                    BackgroundThread.postGUI {
                                        session.goTo(it)
                                    }
                                }
                            }
                        }
                        ttsbinder.setStatusListener(mTTSStatusListener)
                        ttsbinder.setUseEndOfSentenceWorkaround(mTTSUseEndOfSentenceWorkaround)
                        ttsbinder.setUseDictionary(mTTSUseDictionary)
                        ttsbinder.setUseImmobilityTimeout(
                            mTTSUseImmobilityTimeout,
                            mTTSImmobilityTimeoutValue * 1000L
                        )
                        ttsbinder.setSpeechRate(mTTSSpeechRate, null)
                        ttsbinder.retrieveVolume(
                            object : TTSControlService.VolumeResultCallback {
                                override fun onResult(current: Int, max: Int) {
                                    mTTSVolume = current
                                    mTTSMaxVolume = max
                                }
                            })
                        setupTTSVoice()
                    }

                    override fun onFailed() {
                        BackgroundThread.postGUI {
                            host.messages.showMessage(Res.string.tts_init_failure)
                            stopTTSAndClosePanel()
                        }
                    }

                    override fun onTimedOut() {
                        log.error("TTS engine \"$mTTSEngine\" init failure, disabling!")
                        BackgroundThread.postGUI {
                            host.messages.showMessage(
                                Res.string.tts_init_engine_failure,
                                mTTSEngine
                            )
                            host.settings.setSetting(PropNames.App.TTS_ENGINE, "", false)
                            mTTSEngine = ""
                            stopTTSAndClosePanel()
                        }
                    }
                })
            }
        })
    }

    private fun setupTTSVoice() {
        mReaderTtsLifecycle.setupTtsVoice(
            bookInfo = session.book,
            useDocLang = mTTSUseDocLang,
            forceLang = mTTSForceLang,
            voice = mTTSVoice,
            currentLanguage = mTTSCurrentLanguage,
            currentVoiceName = mTTSCurrentVoiceName,
            accessor = mTTSControlServiceAccessor,
            onCurrentLanguageChanged = { value -> mTTSCurrentLanguage = value },
            onCurrentVoiceChanged = { value -> mTTSCurrentVoiceName = value }
        )
    }

    private fun stopTTSAndClosePanel() {
        mReaderTtsLifecycle.stopAndClosePanel(
            accessor = mTTSControlServiceAccessor,
            onSelectionClearedBackground = { mTTSSelection = null },
            onUnbindAccessor = { mTTSControlServiceAccessor?.unbind() },
            onStopService = {
                val intent = Intent(context, TTSControlService::class.java)
                context.stopService(intent)
            },
            onRestoreViewMode = { session.setScrolled(false) },
            onClearSelection = { clearSelection() },
            onPanelClosed = { },
            onUnlockOrientation = { host.device.unlockOrientation() },
            onSaveCurrentBookInfo = { session.save() },
            onResetCurrentLanguageVoice = {
                mTTSCurrentLanguage = ""
                mTTSCurrentVoiceName = ""
            },
            onSpeakingChanged = { value -> mTTSIsSpeaking = value },
            onPanelVisibleChanged = { value -> mTTSPanelVisible = value }
        )
    }

    fun redraw() {
        if (mResizeAllowed)
            session.redraw()
    }

    /** Something lies on the page: no time is counted, even if the window gets the focus back. */
    fun pauseReadingTimer() = session.clock.pause()

    fun resumeReadingTimer() = session.clock.resume()

    /**
     * Stop (and wait stopping) any animation threads
     */
    fun onActivityPause() {
        session.clock.stop()
        mAnimationThread.stopAnimation()
        session.savePlace()
    }

    private fun enableResizeEvents(value: Boolean) {
        mResizeAllowed = value
        if (mResizeAllowed) {
            log.debug("Enable resize events processing")
            if (mLastRequestedWidth > 0 && mLastRequestedHeight > 0) {
                log.debug("process delayed resize event: ${mLastRequestedWidth}x${mLastRequestedHeight}")
                requestResize(mLastRequestedWidth, mLastRequestedHeight)
                mLastRequestedWidth = 0
                mLastRequestedHeight = 0
            }
        } else {
            log.debug("Disabling resize events temporary")
        }
    }

    override fun recycle() {
        mScope.cancel()
        unregisterBatteryReceiver()
        mAnimationThread.shutdown()
        session.dispose()
    }

    // Down here, when everything above is there
    init {
        setup()
    }

    companion object {
        private val log = SRLog.create("creview")
        /** How long a page takes to turn, in milliseconds. */
        private const val TURN_TIME = 300f

        /** How long it takes to scroll by the height of the screen to a selection, in milliseconds. */
        private const val SCROLL_TIME = 3000f

        // Speeds after a finger has let the page go, in pixels per millisecond
        private const val RELEASED_SPEED = 3f
        private const val SLOWEST_TURN = 1.2f
        private const val SLOWEST_SCROLL = 0.3f

        /** In pixels per millisecond², until the page stands still again. */
        private const val SCROLL_ACCELERATION = -0.0028f

        private const val DONT_STRETCH_WHILE_DRAWING = true
        private const val CENTER_PAGE_INSTEAD_OF_RESIZING = true
        private const val SENSORS_THRESHOLD = 5
        private const val SCREEN_EDGE_DP = 24
        private const val PAUSE_DELAY = 400L
        private val TTS_SPEECH_RATE_VALUES = floatArrayOf(
            0.30f, 0.33f, 0.36f, 0.39f, 0.42f, 0.45f, 0.48f, 0.51f, 0.54f, 0.57f,
            0.60f, 0.63f, 0.66f, 0.69f, 0.72f, 0.75f, 0.78f, 0.81f, 0.84f, 0.87f,
            0.90f, 0.93f, 0.96f, 1.00f, 1.10f, 1.20f, 1.30f, 1.40f, 1.50f, 1.60f,
            1.70f, 1.80f, 1.90f, 2.00f, 2.10f, 2.20f, 2.30f, 2.40f, 2.50f, 2.60f,
            2.70f, 2.80f, 2.90f, 3.00f, 3.10f, 3.20f, 3.30f, 3.40f, 3.50f
        )
        private const val BRIGHTNESS_RESET_TIME = 1000L     // 1 sec
        private const val BRIGHTNESS_SHOW_TIME = 1000L      // 1 sec
        private const val BRIGHTNESS_HIDE_INTERVAL = 17L    // 17 ms
        private const val BRIGHTNESS_DEC_VALUE = 5          // alpha decrement value
    }
}
