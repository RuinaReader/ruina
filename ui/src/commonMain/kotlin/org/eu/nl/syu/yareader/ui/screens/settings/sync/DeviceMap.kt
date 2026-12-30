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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.ui.icons.Icons
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.sync.direct.DirectSync
import org.eu.nl.syu.yareader.ui.theme.Literata
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** What two devices are to each other. */
internal enum class Tie { Same, Behind, Disagree }

/**
 * They are drawn as what they are.
 *
 * @property foot how far what the screen stands on reaches below it.
 */
internal enum class DeviceKind(val size: DpSize, val round: Dp, val mark: Dp, val foot: Dp = 0.dp) {
    Phone(DpSize(46.dp, 78.dp), 11.dp, 60.dp), Tablet(DpSize(66.dp, 84.dp), 9.dp, 86.dp),
    Laptop(DpSize(82.dp, 54.dp), 5.dp, 62.dp, foot = 6.dp), Computer(DpSize(88.dp, 58.dp), 5.dp, 64.dp, foot = 13.dp);

    companion object {
        /** What the devices call themselves. Older versions knew only phones and tablets. */
        fun of(name: String?) = when (name) {
            "tablet" -> Tablet
            "laptop" -> Laptop
            "computer" -> Computer
            else -> Phone
        }
    }
}

/**
 * @property note one short line below the name.
 * @property isAway it can't be reached at the moment.
 */
internal data class MappedDevice(val id: String, val name: String, val note: String, val kind: DeviceKind, val icon: AppIcon, val isAway: Boolean = false)

/**
 * The user's devices and how they stand to each other. Two are next to each other, three in a triangle, four in a circle, more on a spine.
 * As long as nothing happens, nothing moves; when something is sent, a small book walks along the line and sews it.
 *
 * @param devices the first one is this device.
 */
@Composable
internal fun DeviceMap(devices: List<MappedDevice>, tie: (String, String) -> Tie, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val line = MaterialTheme.colorScheme.primary
    val broken = MaterialTheme.colorScheme.error
    if (devices.size > MAX_IN_CIRCLE) return DeviceSpine(devices, tie, onOpen, line, broken, modifier)
    BoxWithConstraints(modifier.fillMaxWidth().height(heightFor(devices.size))) {
        val places = remember(devices.size, maxWidth) { placesFor(devices.size, minOf(maxWidth, 460.dp), maxWidth) }
        val walked = remember { Animatable(0f) }
        val passage by rememberPassage(walked) { passed -> devices.any { it.id == passed.device } }
        Canvas(Modifier.fillMaxSize()) {
            for (a in devices.indices) for (b in a + 1 until devices.size) {
                val walking = passage?.takeIf { a == 0 && it.device == devices[b].id }
                val sewn = walking?.let { if (it.isToHere) 1f - walked.value..1f else 0f..walked.value }
                drawTie(places[a].toPx(this), devices[a], places[b].toPx(this), devices[b], tie(devices[a].id, devices[b].id), sewn, line, broken)
            }
        }
        passage?.let { passed ->
            val there = devices.indexOfFirst { it.id == passed.device }
            if (there > 0) WalkingBook(listOf(places[0], places[there]).let { if (passed.isToHere) it.reversed() else it }) { walked.value }
        }
        devices.forEachIndexed { i, device ->
            // Below it, the text of the one on top would be in the way of the lines
            val isBeside = devices.size >= 3 && i == 0
            DeviceShape(device, Modifier.offset(places[i].x - ICON / 2, places[i].y - ICON / 2).size(ICON).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button) { onOpen(device.id) }.semantics { contentDescription = "${device.name}, ${device.note}" })
            DeviceText(
                device, if (isBeside) TextAlign.Start else TextAlign.Center,
                if (isBeside) Modifier.offset(places[i].x + ICON / 2, places[i].y - 22.dp).widthIn(max = maxWidth / 2 - ICON / 2)
                else Modifier.offset(places[i].x - TEXT / 2, places[i].y + ICON / 2 - 2.dp).width(TEXT)
            )
        }
    }
}

/**
 * For more devices than a circle has room for. One thread goes down from this device, like the one in the spine of a book, and
 * the others are sewn to it on both sides. It only shows how they stand to this device.
 */
@Composable
private fun DeviceSpine(devices: List<MappedDevice>, tie: (String, String) -> Tie, onOpen: (String) -> Unit, line: Color, broken: Color, modifier: Modifier) {
    val here = devices[0]
    val others = devices.drop(1)
    val rows = (others.size + 1) / 2
    val rowHeight = ROW * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    BoxWithConstraints(modifier.fillMaxWidth().height(SPINE_TOP + rowHeight * rows)) {
        val middle = maxWidth / 2
        val top = 44.dp
        fun isLeft(i: Int) = i % 2 == 0
        fun rowAt(i: Int) = SPINE_TOP + rowHeight * (i / 2) + rowHeight / 2
        val walked = remember { Animatable(0f) }
        val passage by rememberPassage(walked) { passed -> others.any { it.id == passed.device } }
        val there = others.indexOfFirst { it.id == passage?.device }
        val way = if (there < 0) emptyList() else listOf(
            DpOffset(middle, top), DpOffset(middle, rowAt(there)), DpOffset(middle + (BRANCH + SMALL_ICON / 2) * (if (isLeft(there)) -1 else 1), rowAt(there))
        ).let { if (passage?.isToHere == true) it.reversed() else it }
        Canvas(Modifier.fillMaxSize()) {
            val x = middle.toPx()
            val ties = others.map { tie(here.id, it.id) }
            // Where the book has already been, in distances from this device
            val down = if (there < 0) 0f else (rowAt(there) - top).toPx()
            val whole = down + (BRANCH + SMALL_ICON / 2).toPx()
            val sewn = if (there < 0) null else if (passage?.isToHere == true) whole * (1 - walked.value)..whole else 0f..whole * walked.value
            fun after(distance: Float) = sewn?.let { it.start - distance..it.endInclusive - distance }
            var y = (top + here.kind.size.height / 2 + here.kind.foot + GAP / 2).toPx()
            for (row in 0 until rows) {
                val next = rowAt(row * 2).toPx()
                // The thread is whole as far as there is a device that has everything
                val isWhole = ties.drop(row * 2).any { it == Tie.Same }
                drawThread(Offset(x, y), Offset(x, next), if (isWhole) Tie.Same else Tie.Behind, after(y - top.toPx()).takeIf { row <= there / 2 }, line, broken)
                y = next
            }
            for (i in others.indices) {
                val side = if (isLeft(i)) -1 else 1
                val at = rowAt(i).toPx()
                val start = KNOT.toPx() * 2
                drawThread(Offset(x + side * start, at), Offset(x + side * BRANCH.toPx(), at), ties[i], after(down + start).takeIf { i == there }, line, broken)
            }
            for (row in 0 until rows) drawCircle(line, KNOT.toPx(), Offset(x, rowAt(row * 2).toPx()))
        }
        if (way.isNotEmpty()) WalkingBook(way) { walked.value }
        DeviceShape(here, Modifier.offset(middle - ICON / 2, top - ICON / 2).size(ICON).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button) { onOpen(here.id) }.semantics { contentDescription = "${here.name}, ${here.note}" })
        DeviceText(here, TextAlign.Start, Modifier.offset(middle + ICON / 2 + 4.dp, top - 22.dp).widthIn(max = middle - ICON / 2 - 4.dp))
        others.forEachIndexed { i, device ->
            val width = minOf(middle - BRANCH, 260.dp)
            Row(
                Modifier.offset(if (isLeft(i)) middle - BRANCH - width else middle + BRANCH, rowAt(i) - rowHeight / 2).size(width, rowHeight).clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { onOpen(device.id) }.semantics { contentDescription = "${device.name}, ${device.note}" }
                    .padding(start = if (isLeft(i)) 6.dp else 0.dp, end = if (isLeft(i)) 0.dp else 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                // The bigger drawing keeps its place next to the thread
                if (!isLeft(i)) SmallShape(device)
                DeviceText(device, if (isLeft(i)) TextAlign.End else TextAlign.Start, Modifier.weight(1f), nameLines = 2, noteLines = 3)
                if (isLeft(i)) SmallShape(device)
            }
        }
    }
}

@Composable
private fun SmallShape(device: MappedDevice) =
    Box(Modifier.size(SMALL_ICON), contentAlignment = Alignment.Center) { DeviceShape(device, Modifier.requiredSize(ICON).scale(SMALL)) }

private const val MAX_IN_CIRCLE = 4
private const val SMALL = .7f
private val SMALL_ICON = 66.dp
private val SPINE_TOP = 92.dp
private val ROW = 88.dp
private val BRANCH = 28.dp
private val KNOT = 3.5.dp

/** A straight piece of thread. See [drawTie]. */
private fun DrawScope.drawThread(from: Offset, to: Offset, tie: Tie, sewn: ClosedFloatingPointRange<Float>?, color: Color, broken: Color) {
    val length = hypot(to.x - from.x, to.y - from.y)
    val width = 2.dp.toPx()
    val along = (to - from) / length
    val gap = 6.dp.toPx()
    val count = ((length + gap) / 15.dp.toPx()).roundToInt().coerceAtLeast(1)
    for (i in 0 until count) {
        val first = (length + gap) / count * i
        val last = first + (length + gap) / count - gap
        val isSewn = if (sewn == null) tie != Tie.Behind else first >= sewn.start && last <= sewn.endInclusive
        if (isSewn) drawLine(if (tie == Tie.Disagree) broken else color, from + along * first, from + along * last, width, StrokeCap.Round)
        else drawCircle(color, width * .55f, from + along * ((first + last) / 2), alpha = .7f)
    }
}

private val ICON = 96.dp
private val TEXT = 136.dp
private val GAP = 16.dp

private fun heightFor(count: Int): Dp = when {
    count <= 2 -> 156.dp
    count == 3 -> 296.dp
    else -> 380.dp
}

private fun placesFor(count: Int, width: Dp, whole: Dp): List<DpOffset> {
    val middle = whole / 2
    val half = (width - TEXT) / 2
    return when (count) {
        1 -> listOf(DpOffset(middle, 46.dp))
        2 -> listOf(DpOffset(middle - half, 46.dp), DpOffset(middle + half, 46.dp))
        3 -> listOf(DpOffset(middle, 48.dp), DpOffset(middle - half, 198.dp), DpOffset(middle + half, 198.dp))
        else -> List(count) { i ->
            val angle = -PI / 2 + 2 * PI * i / count
            DpOffset(middle + half * cos(angle).toFloat(), 164.dp + 116.dp * sin(angle).toFloat())
        }
    }
}

private fun DpOffset.toPx(scope: DrawScope) = with(scope) { Offset(x.toPx(), y.toPx()) }

/**
 * A thread like the one in the spine of a book. A dot stands for every stitch that is still missing.
 *
 * @param sewn the part of the way where a book has already been, while one walks.
 */
private fun DrawScope.drawTie(
    from: Offset, one: MappedDevice, to: Offset, other: MappedDevice, tie: Tie, sewn: ClosedFloatingPointRange<Float>?, color: Color, broken: Color
) {
    val length = hypot(to.x - from.x, to.y - from.y)
    // How far the line stays away from the middle of a device, so that it begins at the same distance from every edge
    fun edge(device: MappedDevice, isAbove: Boolean): Float {
        val size = device.kind.size
        val foot = if (isAbove) device.kind.foot else 0.dp
        return length * minOf((size.width / 2 + GAP).toPx() / abs(to.x - from.x), (size.height / 2 + foot + GAP / 2).toPx() / abs(to.y - from.y))
    }
    val cut = edge(one, isAbove = to.y > from.y)
    val cutThere = edge(other, isAbove = from.y > to.y)
    if (length <= cut + cutThere) return
    fun at(distance: Float) = from + (to - from) * (distance / length)
    val start = at(cut)
    val end = at(length - cutThere)
    val middle = (cut + length - cutThere) / 2
    val width = 2.dp.toPx()
    when (tie) {
        Tie.Same, Tie.Behind -> {
            val gap = 6.dp.toPx()
            val room = length - cut - cutThere + gap
            val count = (room / 15.dp.toPx()).roundToInt().coerceAtLeast(1)
            for (i in 0 until count) {
                val first = cut + room / count * i
                val last = first + room / count - gap
                val isSewn = if (sewn == null) tie == Tie.Same else first / length >= sewn.start && last / length <= sewn.endInclusive
                if (isSewn) drawLine(color, at(first), at(last), width, StrokeCap.Round)
                else drawCircle(color, width * .55f, at((first + last) / 2), alpha = .7f)
            }
        }
        Tie.Disagree -> {
            val along = (to - from) / length
            val across = Offset(-along.y, along.x)
            // Cut through: two short strokes with nothing between them
            for ((edge, side) in listOf(start to -1f, end to 1f)) {
                drawLine(broken, edge, at(middle + side * 9.dp.toPx()), width * 1.3f, StrokeCap.Round)
                val stroke = at(middle + side * 3.5.dp.toPx())
                val lean = along * 2.5.dp.toPx() + across * 7.dp.toPx()
                drawLine(broken, stroke - lean, stroke + lean, width * 1.3f, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun DeviceShape(device: MappedDevice, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(device.kind.round)
        Box(
            Modifier
                .size(device.kind.size)
                .clip(shape)
                .background(device.icon.background)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .6f), shape),
            contentAlignment = Alignment.Center
        ) {
            // The drawing has the empty edge of an icon around it
            Image(painterResource(device.icon.mark), contentDescription = null, modifier = Modifier.requiredSize(device.kind.mark))
        }
        when (device.kind) {
            DeviceKind.Laptop -> Box(Modifier.offset(y = device.kind.size.height / 2 + 3.dp), contentAlignment = Alignment.TopCenter) {
                Foot(device.kind.size.width + 14.dp, 5.dp)
                // To open it
                Box(Modifier.requiredSize(16.dp, 2.dp).background(MaterialTheme.colorScheme.outlineVariant))
            }
            DeviceKind.Computer -> Column(Modifier.offset(y = device.kind.size.height / 2 + 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.requiredSize(12.dp, 8.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = .7f)))
                Foot(38.dp, 4.dp)
            }
            else -> Unit
        }
        if (device.isAway) Icon(
            Icons.Outlined.LinkOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .offset(device.kind.size.width / 2 - 2.dp, device.kind.size.height / 2 - 4.dp)
                .size(28.dp)
                .background(MaterialTheme.colorScheme.background, CircleShape)
                .padding(3.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
                .padding(4.dp)
        )
    }
}

@Composable
private fun Foot(width: Dp, height: Dp) =
    Box(Modifier.requiredSize(width, height).clip(RoundedCornerShape(bottomStart = height, bottomEnd = height)).background(MaterialTheme.colorScheme.outline))

@Composable
private fun DeviceText(device: MappedDevice, align: TextAlign, modifier: Modifier, nameLines: Int = 1, noteLines: Int = 2) {
    // Said by the device itself
    Column(modifier.clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            device.name, Modifier.fillMaxWidth(), textAlign = align, maxLines = nameLines, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall, fontFamily = Literata, fontWeight = FontWeight.SemiBold
        )
        Text(
            device.note, Modifier.fillMaxWidth(), textAlign = align, maxLines = noteLines, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** What is on its way just now, one after the other. [walked] says how far it is. */
@Composable
private fun rememberPassage(walked: Animatable<Float, *>, isShown: (DirectSync.Passage) -> Boolean): State<DirectSync.Passage?> {
    val shown by rememberUpdatedState(isShown)
    val current = remember { mutableStateOf<DirectSync.Passage?>(null) }
    LaunchedEffect(Unit) {
        if (!AppServices.current.areAnimationsOn) return@LaunchedEffect
        DeviceSync.current.direct.passages.collect { passage ->
            if (!shown(passage)) return@collect
            walked.snapTo(0f)
            current.value = passage
            walked.animateTo(1f, tween(WALK_MS, easing = FastOutSlowInEasing))
            current.value = null
        }
    }
    return current
}

@Composable
private fun WalkingBook(way: List<DpOffset>, walked: () -> Float) {
    Canvas(Modifier.fillMaxSize()) {
        val share = walked()
        val steps = abs(sin(share * PI.toFloat() * STEPS))
        val at = along(way.map { it.toPx(this) }, share) + Offset(0f, -10.dp.toPx() - 6.dp.toPx() * steps)
        // It comes out of one device and goes into the other
        val alpha = (minOf(share, 1 - share) * 7f - .35f).coerceIn(0f, 1f)
        drawBook(at, alpha, 5f * sin(share * PI.toFloat() * STEPS))
    }
}

/** @return the place after this share of the way. */
private fun along(way: List<Offset>, share: Float): Offset {
    val lengths = way.zipWithNext { a, b -> (b - a).getDistance() }
    var left = lengths.sum() * share
    for ((i, length) in lengths.withIndex()) {
        if (left <= length) return way[i] + (way[i + 1] - way[i]) * (left / length)
        left -= length
    }
    return way.last()
}

private fun DrawScope.drawBook(middle: Offset, alpha: Float, tilt: Float) = rotate(tilt, middle) {
    val width = 18.dp.toPx()
    val height = 24.dp.toPx()
    translate(middle.x - width / 2, middle.y - height / 2) {
        val round = CornerRadius(2.dp.toPx())
        val edge = 2.dp.toPx()
        drawRoundRect(Color(0xFF4B1F2B), Offset(edge, edge * 1.4f), Size(width, height), round, alpha = alpha)
        drawRoundRect(Color(0xFFEFE8D8), Offset(edge * .5f, edge * .7f), Size(width, height), round, alpha = alpha)
        drawRoundRect(Color(0xFF8B3A4A), Offset.Zero, Size(width, height), round, alpha = alpha)
        drawRect(Color(0xFF6D2A39), Offset(width * .14f, 0f), Size(width * .07f, height), alpha = alpha)
        for ((y, share) in listOf(.28f to .46f, .43f to .3f))
            drawRect(Color(0xFFE9C98A), Offset(width * .36f, height * y), Size(width * share, 1.4.dp.toPx()), alpha = alpha)
    }
}

private const val WALK_MS = 1900
private const val STEPS = 7
