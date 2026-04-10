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

package org.eu.nl.syu.yareader.reader.helpers

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.tts.OnTTSCreatedListener
import org.eu.nl.syu.yareader.tts.TTSControlBinder
import org.eu.nl.syu.yareader.tts.TTSControlService
import org.eu.nl.syu.yareader.tts.TTSControlServiceAccessor

internal class ReaderTtsLifecycle(private val context: Context) {
    private val log = SRLog.create("ReaderTtsLifecycle")

    fun startControlService(bookInfo: BookInfo?) {
        val intent = Intent(
            TTSControlService.TTS_CONTROL_ACTION_PREPARE,
            Uri.EMPTY,
            context,
            TTSControlService::class.java
        )
        intent.putExtras(Bundle().apply {
            putParcelable("bookInfo", bookInfo)
        })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            context.startForegroundService(intent)
        else
            context.startService(intent)
    }

    fun setupTtsVoice(
        bookInfo: BookInfo?,
        useDocLang: Boolean,
        forceLang: String,
        voice: String,
        currentLanguage: String,
        currentVoiceName: String,
        accessor: TTSControlServiceAccessor?,
        onCurrentLanguageChanged: (String) -> Unit,
        onCurrentVoiceChanged: (String) -> Unit
    ) {
        if (useDocLang) {
            val bookLang = bookInfo?.language ?: ""
            if (bookLang.isNotEmpty()) {
                log.debug("trying to set TTS language to \"$bookLang\"")
                accessor?.runWithService(
                    object : TTSControlServiceAccessor.Callback {
                        override fun run(ttsbinder: TTSControlBinder) {
                            ttsbinder.setLanguage(
                                bookLang,
                                object : TTSControlService.BooleanResultCallback {
                                    override fun onResult(result: Boolean) {
                                        onCurrentLanguageChanged(bookLang)
                                        onCurrentVoiceChanged("")
                                        if (result)
                                            log.debug("setting TTS language to \"$bookLang\" successful.")
                                        else
                                            log.error("Failed to set TTS language to \"$bookLang\".")
                                    }
                                }
                            )
                        }
                    }
                )
            } else {
                log.error("Failed to detect book's language, will be used system default!")
            }
            return
        }

        val selectVoiceLambda = {
            if (voice.isNotEmpty() && voice != currentVoiceName) {
                accessor?.runWithService(
                    object : TTSControlServiceAccessor.Callback {
                        override fun run(ttsbinder: TTSControlBinder) {
                            ttsbinder.setVoice(
                                voice,
                                object : TTSControlService.BooleanResultCallback {
                                    override fun onResult(result: Boolean) {
                                        onCurrentVoiceChanged(voice)
                                        if (result) {
                                            log.debug("Set voice \"$voice\" successful")
                                        } else {
                                            log.error("Failed to set voice \"$voice\"!")
                                        }
                                    }
                                }
                            )
                        }
                    }
                )
            }
        }

        if (forceLang.isNotEmpty() && forceLang != currentLanguage) {
            accessor?.runWithService(
                object : TTSControlServiceAccessor.Callback {
                    override fun run(ttsbinder: TTSControlBinder) {
                        ttsbinder.setLanguage(
                            forceLang,
                            object : TTSControlService.BooleanResultCallback {
                                override fun onResult(result: Boolean) {
                                    onCurrentLanguageChanged(forceLang)
                                    onCurrentVoiceChanged("")
                                    if (result) {
                                        log.debug("Set language \"$forceLang\" successful")
                                    } else {
                                        log.error("Failed to set language \"$forceLang\"!")
                                    }
                                    selectVoiceLambda()
                                }
                            }
                        )
                    }
                }
            )
        } else {
            selectVoiceLambda()
        }
    }

    fun stopAndClosePanel(
        accessor: TTSControlServiceAccessor?,
        onSelectionClearedBackground: () -> Unit,
        onUnbindAccessor: () -> Unit,
        onStopService: () -> Unit,
        onRestoreViewMode: () -> Unit,
        onClearSelection: () -> Unit,
        onPanelClosed: () -> Unit,
        onUnlockOrientation: () -> Unit,
        onSaveCurrentBookInfo: () -> Unit,
        onResetCurrentLanguageVoice: () -> Unit,
        onSpeakingChanged: (Boolean) -> Unit,
        onPanelVisibleChanged: (Boolean) -> Unit
    ) {
        val cleanup = {
            BackgroundThread.postBackground { onSelectionClearedBackground() }
            onUnbindAccessor()
            onStopService()
            onRestoreViewMode()
            onClearSelection()
            onPanelVisibleChanged(false)
            onSpeakingChanged(false)
            onSaveCurrentBookInfo()
            onResetCurrentLanguageVoice()
            onUnlockOrientation()
            onPanelClosed()
        }

        if (accessor == null) {
            cleanup()
            return
        }

        accessor.runWithService(object : TTSControlServiceAccessor.Callback {
            override fun run(ttsbinder: TTSControlBinder) {
                ttsbinder.stop(object : TTSControlService.BooleanResultCallback {
                    override fun onResult(result: Boolean) {
                        BackgroundThread.postGUI { cleanup() }
                    }
                })
            }
        })
    }
}