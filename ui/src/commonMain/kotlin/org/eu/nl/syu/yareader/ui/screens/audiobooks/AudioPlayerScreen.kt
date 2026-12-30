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

package org.eu.nl.syu.yareader.ui.screens.audiobooks

import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import org.eu.nl.syu.yareader.ui.components.besideWindowButtons
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.eu.nl.syu.yareader.audio.AudioProblem
import org.eu.nl.syu.yareader.playback.AudiobookPlayer
import org.eu.nl.syu.yareader.playback.SleepGoal
import org.eu.nl.syu.yareader.ui.components.IncognitoButton
import org.eu.nl.syu.yareader.ui.components.book.BackButton
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.components.tape.Cassette
import org.eu.nl.syu.yareader.ui.components.tape.TapeLook
import org.eu.nl.syu.yareader.ui.components.tape.rememberTapeLook
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.BookTool
import org.eu.nl.syu.yareader.ui.components.book.Endpaper
import org.eu.nl.syu.yareader.ui.theme.BookTheme
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import java.util.Locale
import kotlin.math.roundToLong
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.playback.AudioSkips
import org.jetbrains.compose.resources.pluralStringResource

private enum class Drawer { Speed, Sleep }

/** The cassette with the book, and all that one needs while listening to it. */
@Composable
fun AudioPlayerScreen(bookId: Long, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val current by player.now.collectAsState()
    // After the system has ended the app in the meantime there is nothing in the player
    LaunchedEffect(bookId) {
        if (player.now.value == null) library.find(bookId)?.let { player.open(it, play = false) }
    }
    val now = current
    val look by rememberTapeLook(now?.book, with(LocalDensity.current) { 160.dp.roundToPx() })
    var showsChapters by rememberSaveable { mutableStateOf(false) }

    BookTheme(look?.colors?.let { BookTint(it.ground, it.accent) }) {
        if (now == null) {
            Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                BackButton(onBack, Modifier.statusBarPaddingIfHidden(showIncognitoStrip).padding(start = 12.dp, top = 8.dp))
            }
        } else if (showsChapters) {
            BackHandler { showsChapters = false }
            Chapters(now, look, showIncognitoStrip, onBack = { showsChapters = false })
        } else {
            Player(now, look, showIncognitoStrip, onBack, onShowChapters = { showsChapters = true })
        }
    }
}

@Composable
private fun Chapters(now: AudiobookPlayer.Now, look: TapeLook?, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    ChapterScreen(
        title = stringResource(Res.string.audio_chapters_title),
        subtitle = now.book.title,
        onBack = onBack,
        showIncognitoStrip = showIncognitoStrip,
        marble = look?.colors?.marble,
        seed = look?.colors?.seed ?: 0f,
        // The one before is seen as well, to know where one is
        state = rememberLazyListState(if (now.index > 3) now.index else 0)
    ) {
        itemsIndexed(now.chapters, key = { _, it -> it.uri }) { index, chapter ->
            AudioChapterRow(chapter, isCurrent = index == now.index, isPlaying = now.isPlaying, side = CHAPTER_MARGIN, onClick = {
                if (index != now.index) player.goToChapter(index)
                onBack()
            })
        }
    }
}

@Composable
private fun Player(now: AudiobookPlayer.Now, look: TapeLook?, showIncognitoStrip: Boolean, onBack: () -> Unit, onShowChapters: () -> Unit) {
    val position by player.position.collectAsState()
    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val isLying = maxWidth > maxHeight
        val cassette = @Composable { modifier: Modifier ->
            Cassette(
                look, now.book.title, now.book.artist.orEmpty(), length = spokenTime(now.chapters.sumOf { it.durationMs }),
                heard = { heardShare(now.chapters, now.index, position) },
                isPlaying = now.isPlaying && !now.isWaiting,
                modifier = modifier
            )
        }
        Endpaper(
            look?.colors?.marble, look?.colors?.seed ?: 0f,
            // Sideways the text lies on it
            strength = if (isLying) .26f else .62f,
            modifier = Modifier.fillMaxWidth().height(if (isLying) maxHeight else maxHeight * .5f)
        )
        if (isLying) {
            Row(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(start = 40.dp, end = 32.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(44.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) { cassette(Modifier.widthIn(max = 520.dp).fillMaxWidth()) }
                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) { Controls(now, { position }, onShowChapters) }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp).padding(top = 64.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    cassette(Modifier.widthIn(max = 700.dp).fillMaxWidth())
                }
                Column(modifier = Modifier.widthIn(max = 620.dp)) { Controls(now, { position }, onShowChapters) }
            }
        }
        BackButton(onBack, Modifier.statusBarPaddingIfHidden(showIncognitoStrip).padding(start = 12.dp, top = 8.dp))
        IncognitoButton(Modifier.align(Alignment.TopEnd).statusBarPaddingIfHidden(showIncognitoStrip).padding(top = 8.dp).besideWindowButtons(12.dp))
    }
}

@Composable
private fun Controls(now: AudiobookPlayer.Now, position: () -> Long, onShowChapters: () -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val speed by player.speed.collectAsState()
    val skips = remember { AudioSkips.of(AppServices.current.settings) }
    // In whole minutes, so that the text is only made again when it changes
    val left by remember(now.chapters, now.index, speed) {
        derivedStateOf { (now.chapters.sumOf { it.durationMs } * (1f - heardShare(now.chapters, now.index, position())) / speed / 60_000f).roundToLong() * 60_000L }
    }
    Text(
        text = now.chapter?.title.orEmpty(),
        modifier = Modifier.fillMaxWidth(),
        style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = 23.sp, lineHeight = 29.sp),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
    val place = listOfNotNull(
        if (now.chapters.size > 1) stringResource(Res.string.audio_chapter_of, now.index + 1, now.chapters.size) else null,
        // How long it really takes
        if (left > 0) stringResource(Res.string.audio_left, spokenTime(left)) else null
    )
    Text(
        text = now.problem?.let { problemText(it) } ?: place.joinToString(" · "),
        modifier = Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = if (now.problem != null) MaterialTheme.colorScheme.error else quiet
    )
    TimeScrubber(position, now.chapter?.durationMs ?: 0L, player::seekTo, Modifier.padding(top = 14.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Turn(Icons.Filled.SkipPrevious, Res.string.audio_previous) { player.previousChapter() }
        Skip(skips.back, isForward = false)
        Surface(onClick = player::toggle, modifier = Modifier.size(78.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
            Box(contentAlignment = Alignment.Center) {
                if (now.isWaiting) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 3.dp)
                } else {
                    Icon(
                        if (now.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(if (now.isPlaying) Res.string.audio_pause else Res.string.audio_play),
                        modifier = Modifier.size(42.dp)
                    )
                }
            }
        }
        Skip(skips.forward, isForward = true)
        Turn(Icons.Filled.SkipNext, Res.string.audio_next, isEnabled = now.index < now.chapters.lastIndex) { player.nextChapter() }
    }
    Tools(now, speed, onShowChapters)
}

@Composable
private fun problemText(problem: AudioProblem) = stringResource(
    when (problem) {
        AudioProblem.NO_PLAYER -> Res.string.audio_needs_mpv
        AudioProblem.NO_DEVICE -> Res.string.audio_no_device
        AudioProblem.FILE_MISSING -> Res.string.audio_file_missing
        AudioProblem.NO_ACCESS -> Res.string.audio_no_access
        AudioProblem.NOT_AUDIO, AudioProblem.OTHER -> Res.string.audio_failed
    }
)

@Composable
private fun Turn(icon: ImageVector, label: StringResource, isEnabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = isEnabled, modifier = Modifier.size(56.dp)) {
        Icon(icon, contentDescription = stringResource(label), modifier = Modifier.size(34.dp))
    }
}

/** An arrow around the number of seconds. */
@Composable
private fun Skip(seconds: Int, isForward: Boolean) {
    val label = pluralStringResource(if (isForward) Res.plurals.audio_forward else Res.plurals.audio_back, seconds, seconds)
    IconButton(onClick = { player.skip((if (isForward) seconds else -seconds) * 1000L) }, modifier = Modifier.size(56.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Replay, contentDescription = label, modifier = Modifier.size(34.dp).graphicsLayer { scaleX = if (isForward) -1f else 1f })
            // A part of the drawing, so it doesn't grow with the text. The middle of the circle is a little below that of the icon
            val size = with(LocalDensity.current) { 9.5.dp.toSp() }
            Text(
                "$seconds", modifier = Modifier.offset(y = 1.4.dp).clearAndSetSemantics {},
                style = TextStyle(fontSize = size, lineHeight = size, fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
private fun Tools(now: AudiobookPlayer.Now, speed: Float, onShowChapters: () -> Unit) {
    val sleep by player.sleep.collectAsState()
    var drawer by remember { mutableStateOf<Drawer?>(null) }
    AnimatedContent(
        targetState = drawer,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        transitionSpec = { (fadeIn(tween(160)) + expandVertically()) togetherWith (fadeOut(tween(90)) + shrinkVertically()) },
        label = "drawer"
    ) { open ->
        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (open) {
                Drawer.Speed -> for (choice in SPEEDS) {
                    FilterChip(selected = choice == speed, onClick = { player.setSpeed(choice) }, label = { Text(speedName(choice)) })
                }
                Drawer.Sleep -> {
                    fun choose(choose: AudiobookPlayer.() -> Unit) {
                        player.choose()
                        drawer = null
                    }
                    if (sleep != null) FilterChip(selected = false, onClick = { choose { cancelSleep() } }, label = { Text(stringResource(Res.string.audio_sleep_off)) })
                    FilterChip(
                        selected = sleep == SleepGoal.EndOfChapter, onClick = { choose { sleepAtChapterEnd() } },
                        label = { Text(stringResource(Res.string.audio_sleep_chapter)) }
                    )
                    for (minutes in SLEEPS) {
                        FilterChip(
                            selected = false,
                            onClick = { choose { sleepIn(minutes * 60_000L) } },
                            label = { Text(stringResource(Res.string.audio_minutes, minutes)) }
                        )
                    }
                }
                null -> Unit
            }
        }
    }
    Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        BookTool(Icons.Outlined.Speed, stringResource(Res.string.audio_speed, speedName(speed)), { drawer = if (drawer == Drawer.Speed) null else Drawer.Speed }, Modifier.weight(1f))
        BookTool(Icons.Outlined.Bedtime, sleepName(sleep), { drawer = if (drawer == Drawer.Sleep) null else Drawer.Sleep }, Modifier.weight(1f))
        if (now.chapters.size > 1) {
            BookTool(Icons.AutoMirrored.Outlined.FormatListBulleted, stringResource(Res.string.audio_chapters_title), onShowChapters, Modifier.weight(1f))
        }
    }
}

private val SPEEDS = listOf(.8f, .9f, 1f, 1.1f, 1.2f, 1.3f, 1.5f, 1.75f, 2f, 2.5f)
private val SLEEPS = listOf(10, 15, 20, 30, 45, 60, 90)

private fun speedName(speed: Float) = String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.') + "×"

@Composable
private fun sleepName(sleep: SleepGoal?): String {
    val left by produceState(0L, sleep) {
        while (sleep is SleepGoal.At) {
            value = player.timeLeft(sleep)
            delay(1000)
        }
    }
    return when (sleep) {
        null -> stringResource(Res.string.audio_sleep)
        SleepGoal.EndOfChapter -> stringResource(Res.string.audio_sleep_chapter)
        is SleepGoal.At -> stringResource(Res.string.audio_sleep_in, clock(left))
    }
}

/** The way through a chapter, cut like the edge of a book, with a ribbon at the place where one is. */
@Composable
private fun TimeScrubber(position: () -> Long, duration: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val length = duration.coerceAtLeast(1L)
    var dragged by remember { mutableStateOf<Float?>(null) }
    val share = dragged ?: (position().toFloat() / length).coerceIn(0f, 1f)
    val shownShare by rememberUpdatedState(share)
    val seek by rememberUpdatedState(onSeek)
    val shown = (share * length).toLong()
    val ink = MaterialTheme.colorScheme.onSurface
    val ribbonColor = MaterialTheme.colorScheme.primary
    val label = stringResource(Res.string.audio_place)
    Column(modifier = modifier) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .semantics {
                    contentDescription = label
                    stateDescription = "${clock(shown)} / ${clock(duration)}"
                    progressBarRangeInfo = ProgressBarRangeInfo(share, 0f..1f)
                    setProgress { target ->
                        seek((target.coerceIn(0f, 1f) * length).toLong())
                        true
                    }
                }
                .pointerInput(length) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        fun shareAt(x: Float) = (x / size.width).coerceIn(0f, 1f)
                        dragged = shareAt(down.position.x)
                        val isFinished = horizontalDrag(down.id) { change ->
                            change.consume()
                            dragged = shareAt(change.position.x)
                        }
                        dragged?.takeIf { isFinished }?.let { seek((it * length).toLong()) }
                        dragged = null
                    }
                }
                .drawWithCache {
                    val count = (size.width / 5.dp.toPx()).toInt().coerceAtLeast(1)
                    val gap = size.width / count
                    val thickness = 1.5f.dp.toPx()
                    val bottom = size.height - 3.dp.toPx()
                    val ribbon = Path()
                    onDrawBehind {
                        val at = shownShare * size.width
                        for (i in 0..count) {
                            val x = i * gap
                            val height = 24.dp.toPx() - (i * 37 % 5) * .8f.dp.toPx()
                            drawRect(ink, Offset(x - thickness / 2, bottom - height), Size(thickness, height), alpha = if (x <= at) .7f else .22f)
                        }
                        val width = 14.dp.toPx()
                        val left = (at - width / 2).coerceIn(0f, size.width - width)
                        val length = if (dragged != null) size.height else size.height * .86f
                        ribbon.rewind()
                        ribbon.moveTo(left, 0f)
                        ribbon.lineTo(left + width, 0f)
                        ribbon.lineTo(left + width, length)
                        ribbon.lineTo(left + width / 2, length - width * .45f)
                        ribbon.lineTo(left, length)
                        ribbon.close()
                        drawPath(ribbon, ribbonColor)
                    }
                }
        )
        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val quiet = MaterialTheme.colorScheme.onSurfaceVariant
            Text(clock(shown), style = MaterialTheme.typography.bodyMedium, color = quiet)
            Text("−" + clock(duration - shown), style = MaterialTheme.typography.bodyMedium, color = quiet, textAlign = TextAlign.End)
        }
    }
}

/** What is heard, above the bar at the bottom of the library: from here one gets back to it. */
@Composable
internal fun ListeningBar(onOpenPlayer: (Long) -> Unit) {
    val current by player.now.collectAsState()
    val now = current ?: return
    val look by rememberTapeLook(now.book, with(LocalDensity.current) { 160.dp.roundToPx() })
    val position by player.position.collectAsState()
    BookTheme(look?.colors?.let { BookTint(it.ground, it.accent) }) {
        val line = MaterialTheme.colorScheme.primary
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth().clickable { now.book.id?.let(onOpenPlayer) }
        ) {
            Row(
                modifier = Modifier
                    .drawWithCache { onDrawBehind { drawRect(line, size = Size(size.width * heardShare(now.chapters, now.index, position), 2.dp.toPx())) } }
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Cassette(
                    look, "", "", heard = { heardShare(now.chapters, now.index, position) }, isPlaying = now.isPlaying && !now.isWaiting,
                    modifier = Modifier.height(44.dp).clip(MaterialTheme.shapes.extraSmall)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        now.book.title, style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        now.chapter?.title.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = player::toggle) {
                    Icon(
                        if (now.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(if (now.isPlaying) Res.string.audio_pause else Res.string.audio_play)
                    )
                }
                if (!now.isPlaying) {
                    IconButton(onClick = { player.stop() }) {
                        Icon(Icons.Outlined.Close, contentDescription = stringResource(Res.string.audio_stop))
                    }
                }
            }
        }
    }
}
