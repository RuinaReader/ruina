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

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.ui.icons.Icons
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.sync.direct.DirectSync.Failure
import org.eu.nl.syu.yareader.sync.direct.DirectSync.Meeting
import org.eu.nl.syu.yareader.ui.components.Choice
import org.eu.nl.syu.yareader.ui.components.ChoiceBlock
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Two devices get to know each other: one shows a code, the other one scans it. */
@Composable
internal fun ConnectDeviceScreen(showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val state by DeviceSync.current.direct.state.collectAsState()
    var isScanning by rememberSaveable { mutableStateOf(false) }
    // Without the camera a copied code can still be used
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isScanning = true }
    fun scan() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) isScanning = true
        else cameraLauncher.launch(Manifest.permission.CAMERA)
    }
    BackHandler(isScanning && state.meeting == null) { isScanning = false }
    val view = LocalView.current
    DisposableEffect(Unit) {
        // Nobody touches a device that another one is looking at
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            if (context.findActivity()?.isChangingConfigurations != true) DeviceSync.current.direct.endMeeting()
        }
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
                    meeting == null && isScanning -> Scanning { text ->
                        isScanning = false
                        DeviceSync.current.direct.ask(text)
                    }
                    meeting == null -> Beginning(onShow = { DeviceSync.current.direct.offer() }, onScan = ::scan)
                    else -> Meeting(meeting, onAgain = { DeviceSync.current.direct.endMeeting() }, onBack)
                }
            }
        }
    }
}

@Composable
private fun Beginning(onShow: () -> Unit, onScan: () -> Unit) {
    Say(stringResource(Res.string.connect_intro))
    ChoiceBlock(
        choice(Res.string.connect_show, onClick = onShow),
        choice(Res.string.connect_scan, onClick = onScan)
    )
}

@Composable
private fun Scanning(onRead: (String) -> Unit) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var isDone by remember { mutableStateOf(false) }
    fun take(text: String) {
        if (isDone) return
        isDone = true
        onRead(text)
    }
    val context = LocalContext.current
    var isAllowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    // It may be allowed in Android's settings meanwhile
    LifecycleResumeEffect(Unit) {
        isAllowed = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        onPauseOrDispose { }
    }
    var isBroken by remember { mutableStateOf(false) }
    var isNothingCopied by remember { mutableStateOf(false) }
    val canSee = isAllowed && !isBroken
    Say(stringResource(if (canSee) Res.string.connect_scan_hint else if (isAllowed) Res.string.connect_no_camera else Res.string.connect_camera_not_allowed))
    val paste = choice(Res.string.connect_paste, isMain = false, icon = Icons.Outlined.ContentPaste) {
        scope.launch {
            val text = clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text
            if (text.isNullOrBlank()) isNothingCopied = true else take(text.toString())
        }
    }
    if (canSee) ChoiceBlock(paste, modifier = Modifier.widthIn(max = blockWidth())) { CodeScanner(Modifier.fillMaxWidth().aspectRatio(1f), onBroken = { isBroken = true }, ::take) }
    else if (isAllowed) ChoiceBlock(paste)
    else ChoiceBlock(
        choice(Res.string.connect_allow_camera) {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        },
        paste
    )
    if (isNothingCopied) Say(stringResource(Res.string.connect_nothing_copied), isSmall = true)
}

@Composable
private fun Meeting(meeting: Meeting, onAgain: () -> Unit, onBack: () -> Unit) {
    when (meeting) {
        Meeting.Preparing -> Waiting(stringResource(Res.string.connect_preparing))
        is Meeting.Showing -> {
            val clipboard = LocalClipboard.current
            val scope = rememberCoroutineScope()
            var isCopied by remember(meeting.code) { mutableStateOf(false) }
            Say(stringResource(Res.string.connect_showing))
            ChoiceBlock(
                choice(if (isCopied) Res.string.connect_copied else Res.string.connect_copy, isMain = false, icon = if (isCopied) Icons.Outlined.Check else Icons.Outlined.ContentCopy) {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(secretClip(meeting.code)))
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
private fun blockWidth() = (LocalConfiguration.current.screenHeightDp - 120).coerceIn(240, 380).dp

private tailrec fun Context.findActivity(): Activity? = this as? Activity ?: (this as? ContextWrapper)?.baseContext?.findActivity()

/** Whoever has it can ask to be let in, so it isn't shown in the notice of the clipboard. */
private fun secretClip(text: String) = android.content.ClipData.newPlainText("Ruina", text).apply {
    description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
}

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
