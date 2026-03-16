package org.eu.nl.syu.yareader

import android.app.Activity
import android.content.Intent
import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LibraryLaunchSource {
    READER,
    STARTUP,
    EXTERNAL
}

enum class LibraryReturnTarget {
    READER,
    NONE
}

enum class ReaderStartupMode {
    NONE,
    LAST_BOOK
}

sealed interface AppNavigationEvent {
    data class OpenLibrary(
        val pageNo: Int,
        val launchSource: LibraryLaunchSource,
        val returnTarget: LibraryReturnTarget,
        val readerSessionId: String? = null,
        val initialRoute: String? = null,
        val initialBookPath: String? = null,
        val initialBookId: Long? = null
    ) : AppNavigationEvent

    data class OpenReader(
        val openUri: Uri? = null,
        val startupMode: ReaderStartupMode = ReaderStartupMode.NONE
    ) : AppNavigationEvent

    data object CloseCurrent : AppNavigationEvent

    data object ExitApp : AppNavigationEvent
}

/**
 * Single navigation boundary between ReaderActivity and LibraryActivity.
 * All cross-activity navigation goes through this object.
 */
object NavigationCoordinator {

    const val EXTRA_NAV_ORIGIN = "navOrigin"
    private const val NAV_ORIGIN_COORDINATOR = "coordinator"

    data class NavTraceEntry(
        val timestampMs: Long,
        val from: String,
        val event: String
    )

    private val traceEntries = ArrayDeque<NavTraceEntry>()
    private const val maxTraceEntries = 80

    fun navigate(from: Activity, event: AppNavigationEvent) {
        validate(event)
        val fromName = from::class.java.simpleName
        log.debug("navigate(): from=$fromName, event=$event")
        recordTrace(fromName, event)
        when (event) {
            is AppNavigationEvent.OpenLibrary -> {
                from.startActivity(Intent(from, StartupActivity::class.java).apply {
                    setPackage(from.packageName)
                    putExtra(EXTRA_NAV_ORIGIN, NAV_ORIGIN_COORDINATOR)
                    putExtra(LibraryActivity.EXTRA_PAGE_NO, event.pageNo)
                    putExtra(LibraryActivity.EXTRA_LAUNCH_SOURCE, event.launchSource.name)
                    putExtra(LibraryActivity.EXTRA_RETURN_TARGET, event.returnTarget.name)
                    putExtra(LibraryActivity.EXTRA_READER_SESSION_ID, event.readerSessionId)
                    putExtra(LibraryActivity.EXTRA_INITIAL_ROUTE, event.initialRoute)
                    putExtra(LibraryActivity.EXTRA_INITIAL_BOOK_PATH, event.initialBookPath)
                    if (event.initialBookId != null) {
                        putExtra(LibraryActivity.EXTRA_INITIAL_BOOK_ID, event.initialBookId)
                    }
                })
            }

            is AppNavigationEvent.OpenReader -> {
                val readerIntent = if (event.openUri != null) {
                    Intent(Intent.ACTION_VIEW, event.openUri, from, ReaderActivity::class.java)
                } else {
                    Intent(from, ReaderActivity::class.java)
                }
                from.startActivity(readerIntent.apply {
                    setPackage(from.packageName)
                    putExtra(EXTRA_NAV_ORIGIN, NAV_ORIGIN_COORDINATOR)
                    putExtra(ReaderActivity.EXTRA_STARTUP_MODE, event.startupMode.name)
                })
            }

            AppNavigationEvent.ExitApp -> from.finishAffinity()

            AppNavigationEvent.CloseCurrent -> from.finish()
        }
    }

    fun getRecentTraceEntries(): List<NavTraceEntry> {
        synchronized(traceEntries) {
            return traceEntries.toList()
        }
    }

    fun traceUiEvent(from: String, event: String) {
        if (!BuildConfig.DEBUG) return
        synchronized(traceEntries) {
            traceEntries.addLast(
                NavTraceEntry(
                    timestampMs = System.currentTimeMillis(),
                    from = from,
                    event = event
                )
            )
            while (traceEntries.size > maxTraceEntries) {
                traceEntries.removeFirst()
            }
        }
    }

    fun formatTimestamp(timestampMs: Long): String {
        return timeFormatter.format(Date(timestampMs))
    }

    fun isCoordinatorLaunch(intent: Intent?): Boolean {
        return intent?.getStringExtra(EXTRA_NAV_ORIGIN) == NAV_ORIGIN_COORDINATOR
    }

    fun debugWarnIfBypassed(
        entryPoint: String,
        intent: Intent?,
        expectedExternalEntry: Boolean
    ) {
        if (!BuildConfig.DEBUG || expectedExternalEntry) return
        if (isCoordinatorLaunch(intent)) return
        log.warn(
            "debugWarnIfBypassed(): $entryPoint launched without coordinator marker; " +
                "action=${intent?.action}, data=${intent?.dataString}"
        )
    }

    private fun recordTrace(from: String, event: AppNavigationEvent) {
        traceUiEvent(from = from, event = event.toString())
    }

    private fun validate(event: AppNavigationEvent) {
        if (!BuildConfig.DEBUG) return
        when (event) {
            is AppNavigationEvent.OpenLibrary -> {
                if (event.pageNo < 0 || event.pageNo >= LibraryActivity.TABS_COUNT) {
                    throw IllegalArgumentException("Invalid library pageNo=${event.pageNo}")
                }
                if (event.returnTarget == LibraryReturnTarget.READER && event.launchSource != LibraryLaunchSource.READER) {
                    throw IllegalArgumentException("returnTarget=READER requires launchSource=READER")
                }
                if (event.launchSource == LibraryLaunchSource.READER && event.readerSessionId.isNullOrBlank()) {
                    throw IllegalArgumentException("launchSource=READER requires non-empty readerSessionId")
                }
                if (event.launchSource != LibraryLaunchSource.READER && !event.readerSessionId.isNullOrBlank()) {
                    throw IllegalArgumentException("readerSessionId must be null for non-READER launchSource")
                }
            }

            is AppNavigationEvent.OpenReader -> {
                if (event.startupMode == ReaderStartupMode.LAST_BOOK && event.openUri != null) {
                    throw IllegalArgumentException("startupMode=LAST_BOOK cannot include openUri")
                }
                if (event.openUri != null && event.startupMode != ReaderStartupMode.NONE) {
                    throw IllegalArgumentException("openUri navigation must use startupMode=NONE")
                }
            }

            AppNavigationEvent.CloseCurrent,
            AppNavigationEvent.ExitApp -> Unit
        }
    }

    private val log = SRLog.create("nav")
    private val timeFormatter = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
}
