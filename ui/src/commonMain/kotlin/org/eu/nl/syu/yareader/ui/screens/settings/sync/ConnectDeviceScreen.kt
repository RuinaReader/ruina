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

package org.eu.nl.syu.yareader.ui.screens.settings.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.ui.icons.Icons
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.sync.direct.DirectSync.Failure
import org.eu.nl.syu.yareader.sync.direct.DirectSync.Meeting
import org.eu.nl.syu.yareader.sync.direct.PairingCode
import org.eu.nl.syu.yareader.sync.direct.ShortCode
import org.eu.nl.syu.yareader.ui.components.Choice
import org.eu.nl.syu.yareader.ui.components.ChoiceBlock
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.platform.CodeCamera
import org.eu.nl.syu.yareader.ui.platform.StayAwake
import org.eu.nl.syu.yareader.ui.platform.rememberCodeCamera
import org.eu.nl.syu.yareader.ui.platform.secretClip
import org.eu.nl.syu.yareader.ui.platform.textIn
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Two devices get to know each other: one shows a code, the other one scans it. */
@Composable
fun ConnectDeviceScreen(showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val state by DeviceSync.current.direct.state.collectAsState()
    // How the code of the other device is read
    var way by rememberSaveable { mutableStateOf<Way?>(null) }
    // Null where codes are only typed
    val camera = rememberCodeCamera { way = Way.Scan }
    BackHandler(way != null && state.meeting == null) { way = null }
    // Nobody touches a device that another one is looking at
    StayAwake(onGone = { DeviceSync.current.direct.endMeeting() })

    fun read(code: String) {
        way = null
        DeviceSync.current.direct.ask(code)
    }

    ChapterScreen(stringResource(Res.string.connect_title), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val meeting = state.meeting
                when {
                    meeting != null -> Meeting(meeting, onAgain = { DeviceSync.current.direct.endMeeting() }, onBack)
                    way == Way.Scan && camera != null -> Scanning(camera, onType = { way = Way.Type }, ::read)
                    way == Way.Type -> Typing(::read)
                    else -> Beginning(
                        onShow = { DeviceSync.current.direct.offer() },
                        onScan = camera?.let { { if (it.isAllowed) way = Way.Scan else it.ask() } },
                        onType = { way = Way.Type }
                    )
                }
            }
        }
    }
}

private enum class Way { Scan, Type }

/** @param onScan null where there is no camera for it. */
@Composable
private fun Beginning(onShow: () -> Unit, onScan: (() -> Unit)?, onType: () -> Unit) {
    Say(stringResource(if (onScan != null) Res.string.connect_intro else Res.string.connect_intro_computer))
    ChoiceBlock(
        *listOfNotNull(
            choice(Res.string.connect_show, onClick = onShow),
            onScan?.let { choice(Res.string.connect_scan, onClick = it) },
            choice(Res.string.connect_type, isMain = false, onClick = onType)
        ).toTypedArray()
    )
}

@Composable
private fun Scanning(camera: CodeCamera, onType: () -> Unit, onRead: (String) -> Unit) {
    var isDone by remember { mutableStateOf(false) }
    fun take(text: String) {
        if (isDone) return
        isDone = true
        onRead(text)
    }
    var isBroken by remember { mutableStateOf(false) }
    val canSee = camera.isAllowed && !isBroken
    Say(stringResource(if (canSee) Res.string.connect_scan_hint else if (isBroken) Res.string.connect_no_camera else Res.string.connect_camera_not_allowed))
    val type = choice(Res.string.connect_type, isMain = false, onClick = onType)
    if (canSee) ChoiceBlock(type, modifier = Modifier.widthIn(max = blockWidth())) { camera.Picture(Modifier.fillMaxWidth().aspectRatio(1f), onBroken = { isBroken = true }, ::take) }
    else if (isBroken) ChoiceBlock(type)
    else ChoiceBlock(choice(Res.string.connect_allow_camera, onClick = camera::openSettings), type)
}

/** The letters that the other device shows. A long code that was copied there can be pasted too. */
@Composable
private fun Typing(onRead: (String) -> Unit) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var typed by rememberSaveable { mutableStateOf("") }
    var note by remember { mutableStateOf<StringResource?>(null) }
    fun take(text: String) {
        note = null
        if (PairingCode.parse(text) != null) return onRead(text)
        typed = ShortCode.clean(text).take(ShortCode.LENGTH)
        if (typed.length == ShortCode.LENGTH) ShortCode.parse(typed)?.let { onRead(it.letters) } ?: run { note = Res.string.connect_letters_wrong }
    }
    Say(stringResource(Res.string.connect_type_hint))
    LetterField(typed, ::take, isWrong = note == Res.string.connect_letters_wrong, stringResource(Res.string.connect_type), Modifier.widthIn(max = 460.dp).fillMaxWidth())
    note?.let { Say(stringResource(it), isSmall = true) }
    ChoiceBlock(
        choice(Res.string.connect_paste, isMain = false, icon = Icons.Outlined.ContentPaste) {
            scope.launch {
                val text = textIn(clipboard)
                if (text.isNullOrBlank()) note = Res.string.connect_nothing_copied else take(text)
            }
        }
    )
}

@Composable
private fun Meeting(meeting: Meeting, onAgain: () -> Unit, onBack: () -> Unit) {
    when (meeting) {
        Meeting.Preparing -> Waiting(stringResource(Res.string.connect_preparing))
        is Meeting.Showing -> {
            val clipboard = LocalClipboard.current
            val scope = rememberCoroutineScope()
            var isInLetters by rememberSaveable { mutableStateOf(false) }
            var isCopied by remember(meeting.code) { mutableStateOf(false) }
            Say(stringResource(if (isInLetters) Res.string.connect_showing_letters else Res.string.connect_showing))
            SingleChoiceSegmentedButtonRow(Modifier.widthIn(max = blockWidth()).fillMaxWidth()) {
                listOf(Res.string.connect_as_picture, Res.string.connect_as_letters).forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = isInLetters == (index == 1), onClick = { isInLetters = index == 1 },
                        shape = SegmentedButtonDefaults.itemShape(index, 2), label = { Text(stringResource(label)) }
                    )
                }
            }
            if (isInLetters) Letters(
                meeting.letters, Modifier.widthIn(max = 460.dp).fillMaxWidth().padding(vertical = 12.dp)
            )
            else ChoiceBlock(
                choice(if (isCopied) Res.string.connect_copied else Res.string.connect_copy, isMain = false, icon = if (isCopied) Icons.Outlined.Check else Icons.Outlined.ContentCopy) {
                    scope.launch {
                        clipboard.setClipEntry(secretClip(meeting.code))
                        isCopied = true
                    }
                },
                modifier = Modifier.widthIn(max = blockWidth())
            ) { QrCode(meeting.code, stringResource(Res.string.connect_code), Modifier.padding(10.dp).fillMaxWidth()) }
            Say(stringResource(Res.string.connect_showing_note), isSmall = true)
        }
        is Meeting.Asked -> {
            Say(stringResource(Res.string.connect_asked, meeting.name))
            Digits(meeting.digits)
            Say(stringResource(Res.string.connect_compare), isSmall = true)
            ChoiceBlock(
                choice(Res.string.connect_yes) { DeviceSync.current.direct.answer(true) },
                choice(Res.string.connect_no, isMain = false) { DeviceSync.current.direct.answer(false) }
            )
        }
        is Meeting.Asking -> {
            val digits = meeting.digits
            if (digits == null) Waiting(stringResource(Res.string.connect_reaching))
            else {
                Say(stringResource(Res.string.connect_asking))
                Digits(digits)
            }
        }
        is Meeting.Done -> {
            Say(stringResource(Res.string.connect_done, meeting.name))
            ChoiceBlock(choice(Res.string.done, onClick = onBack))
        }
        is Meeting.Failed -> {
            Say(
                stringResource(
                    when (meeting.reason) {
                        Failure.NotACode -> Res.string.connect_not_a_code
                        Failure.NotReached -> Res.string.connect_not_reached
                        Failure.Refused -> Res.string.connect_refused
                        Failure.Expired -> Res.string.connect_expired
                        Failure.NoNetwork -> Res.string.connect_no_network
                    }
                )
            )
            ChoiceBlock(choice(Res.string.connect_again, onClick = onAgain))
        }
    }
}

@Composable
private fun choice(label: StringResource, isMain: Boolean = true, icon: ImageVector? = null, onClick: () -> Unit): Choice {
    val colors = MaterialTheme.colorScheme
    return Choice(
        stringResource(label), if (isMain) colors.primary else colors.surfaceContainerHighest, if (isMain) colors.onPrimary else colors.onSurface, icon = icon, onClick = onClick
    )
}

/** So that a code is seen as a whole, also when a phone lies on its side. */
@Composable
private fun blockWidth() = (with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } - 120.dp).coerceIn(240.dp, 380.dp)

@Composable
private fun Say(text: String, isSmall: Boolean = false) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        style = if (isSmall) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
        color = if (isSmall) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground
    )
}

@Composable
private fun Digits(digits: String) {
    Text(
        text = digits,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = 56.sp, letterSpacing = 10.sp, textAlign = TextAlign.Center),
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun Waiting(text: String) {
    CircularProgressIndicator(Modifier.padding(top = 24.dp))
    Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
}
