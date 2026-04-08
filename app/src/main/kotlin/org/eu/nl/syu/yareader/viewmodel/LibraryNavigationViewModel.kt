package org.eu.nl.syu.yareader.viewmodel

import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import org.eu.nl.syu.yareader.LibraryActivity
import org.eu.nl.syu.yareader.navigation.LibraryLaunchSource
import org.eu.nl.syu.yareader.navigation.LibraryReturnTarget

class LibraryNavigationViewModel(
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    val launchSource: LibraryLaunchSource
        get() = parseLaunchSource(savedStateHandle[LibraryActivity.EXTRA_LAUNCH_SOURCE])

    val returnTarget: LibraryReturnTarget
        get() = parseReturnTarget(savedStateHandle[LibraryActivity.EXTRA_RETURN_TARGET])

    val readerSessionId: String?
        get() = savedStateHandle[LibraryActivity.EXTRA_READER_SESSION_ID]

    val initialPage: Int
        get() = savedStateHandle[LibraryActivity.EXTRA_PAGE_NO] ?: 0

    fun initialize(
        launchSourceRaw: String?,
        returnTargetRaw: String?,
        readerSessionId: String?,
        pageNo: Int
    ) {
        savedStateHandle[LibraryActivity.EXTRA_LAUNCH_SOURCE] = launchSourceRaw
        savedStateHandle[LibraryActivity.EXTRA_RETURN_TARGET] = returnTargetRaw
        savedStateHandle[LibraryActivity.EXTRA_READER_SESSION_ID] = readerSessionId
        savedStateHandle[LibraryActivity.EXTRA_PAGE_NO] = pageNo
    }

    private fun parseLaunchSource(raw: String?): LibraryLaunchSource {
        return try {
            LibraryLaunchSource.valueOf(raw ?: LibraryLaunchSource.EXTERNAL.name)
        } catch (_: Exception) {
            LibraryLaunchSource.EXTERNAL
        }
    }

    private fun parseReturnTarget(raw: String?): LibraryReturnTarget {
        return try {
            LibraryReturnTarget.valueOf(raw ?: LibraryReturnTarget.NONE.name)
        } catch (_: Exception) {
            LibraryReturnTarget.NONE
        }
    }
}
