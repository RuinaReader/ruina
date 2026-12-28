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
import android.content.pm.PackageManager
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.sync.direct.DirectSync
import org.eu.nl.syu.yareader.sync.direct.DirectSync.Failure
import org.eu.nl.syu.yareader.sync.direct.DirectSync.Meeting
import org.eu.nl.syu.yareader.ui.components.Choice
import org.eu.nl.syu.yareader.ui.components.ChoiceBlock
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.theme.Literata

/** Two devices get to know each other: one shows a code, the other one scans it. */
@Composable
internal fun ConnectDeviceScreen(showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val state by DirectSync.state.collectAsState()
    var isScanning by rememberSaveable { mutableStateOf(false) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isScanning = it }
    fun scan() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) isScanning = true
        else cameraLauncher.launch(Manifest.permission.CAMERA)
    }
    DisposableEffect(Unit) { onDispose { DirectSync.endMeeting() } }

    ChapterScreen(stringResource(R.string.connect_title), onBack, showIncognitoStrip = showIncognitoStrip) {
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
                        DirectSync.ask(context, text)
                    }
                    meeting == null -> Beginning(onShow = { DirectSync.offer(context) }, onScan = ::scan)
                    else -> Meeting(meeting, onAgain = { DirectSync.endMeeting() }, onBack)
                }
            }
        }
    }
}

@Composable
private fun Beginning(onShow: () -> Unit, onScan: () -> Unit) {
    Say(stringResource(R.string.connect_intro))
    ChoiceBlock(
        choice(R.string.connect_show, onClick = onShow),
        choice(R.string.connect_scan, onClick = onScan)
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
    Say(stringResource(R.string.connect_scan_hint))
    CodeScanner(Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.large), ::take)
    TextButton(onClick = { scope.launch { clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.let { take(it.toString()) } } }) {
        Text(stringResource(R.string.connect_paste))
    }
}

@Composable
private fun Meeting(meeting: Meeting, onAgain: () -> Unit, onBack: () -> Unit) {
    when (meeting) {
        Meeting.Preparing -> Waiting(stringResource(R.string.connect_preparing))
        is Meeting.Showing -> {
            val clipboard = LocalClipboard.current
            val scope = rememberCoroutineScope()
            Say(stringResource(R.string.connect_showing))
            QrCode(meeting.code, stringResource(R.string.connect_code), Modifier.widthIn(max = 340.dp).fillMaxWidth())
            Say(stringResource(R.string.connect_showing_note), isSmall = true)
            TextButton(onClick = { scope.launch { clipboard.setClipEntry(ClipEntry(secretClip(meeting.code))) } }) { Text(stringResource(R.string.connect_copy)) }
        }
        is Meeting.Asked -> {
            Say(stringResource(R.string.connect_asked, meeting.name))
            Digits(meeting.digits)
            Say(stringResource(R.string.connect_compare), isSmall = true)
            ChoiceBlock(
                choice(R.string.connect_yes) { DirectSync.answer(true) },
                choice(R.string.connect_no, isMain = false) { DirectSync.answer(false) }
            )
        }
        is Meeting.Asking -> {
            val digits = meeting.digits
            if (digits == null) Waiting(stringResource(R.string.connect_reaching))
            else {
                Say(stringResource(R.string.connect_asking))
                Digits(digits)
            }
        }
        is Meeting.Done -> {
            Say(stringResource(R.string.connect_done, meeting.name))
            ChoiceBlock(choice(R.string.done, onClick = onBack))
        }
        is Meeting.Failed -> {
            Say(
                stringResource(
                    when (meeting.reason) {
                        Failure.NotACode -> R.string.connect_not_a_code
                        Failure.NotReached -> R.string.connect_not_reached
                        Failure.Refused -> R.string.connect_refused
                        Failure.Expired -> R.string.connect_expired
                        Failure.NoNetwork -> R.string.connect_no_network
                    }
                )
            )
            ChoiceBlock(choice(R.string.connect_again, onClick = onAgain))
        }
    }
}

@Composable
private fun choice(label: Int, isMain: Boolean = true, onClick: () -> Unit): Choice {
    val colors = MaterialTheme.colorScheme
    return Choice(
        stringResource(label), if (isMain) colors.primary else colors.surfaceContainerHighest, if (isMain) colors.onPrimary else colors.onSurface, onClick = onClick
    )
}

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
