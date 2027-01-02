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

package org.eu.nl.syu.yareader.ui.components.book

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import org.eu.nl.syu.yareader.ui.components.besideWindowButtonsHeight
import org.eu.nl.syu.yareader.ui.components.besideWindowButtons
import org.eu.nl.syu.yareader.ui.platform.PageScrollbar
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.ui.components.IncognitoButton
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.components.book.Endpaper
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.LocalMarble
import org.jetbrains.compose.resources.stringResource

/** The space beside the text of a chapter. What goes from edge to edge brings its own. */
val CHAPTER_MARGIN = 28.dp

/** Lines that are longer are hard to follow, and a switch would be far away from what it is for. */
private val CHAPTER_WIDTH = 680.dp

/** How much of the paper can be seen before anything is scrolled, below the clock. */
private val PAPER_HEIGHT = 118.dp

/** How far the page fades out where it lies on the paper. */
private val PAGE_EDGE = 40.dp

/** The lower end of the way back and the title. */
private val HEAD_HEIGHT = 60.dp

/**
 * A screen that is a list below marbled paper. The paper, the way back and the title stay where they are, and the page
 * slides over the paper.
 *
 * @param marble the colours of the paper: those of a book, on a screen that is about it.
 * @param bar stays at the bottom, for the buttons that end what is done here.
 * @param fadesTitle another title fades in, for a page that changes while it is looked at.
 */
@Composable
fun ChapterScreen(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    showIncognitoStrip: Boolean = false,
    marble: IntArray? = LocalMarble.current,
    seed: Float = 2f,
    state: LazyListState = rememberLazyListState(),
    bar: (@Composable () -> Unit)? = null,
    fadesTitle: Boolean = false,
    content: LazyListScope.() -> Unit
) {
    val ground = MaterialTheme.colorScheme.background
    // The strip is already below the clock
    val clock = if (showIncognitoStrip) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val paperHeight = clock + if (marble?.isEmpty() == true) HEAD_HEIGHT + 12.dp else PAPER_HEIGHT
    // Where the page begins. It is only asked for while drawing, so that scrolling doesn't compose anything
    fun Density.pageTop() = if (state.firstVisibleItemIndex > 0) 0f else (paperHeight.toPx() - state.firstVisibleItemScrollOffset).coerceAtLeast(0f)

    Column(modifier = modifier.fillMaxSize().background(ground).imePadding()) {
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            val side = max(0.dp, (maxWidth - CHAPTER_WIDTH) / 2)
            val bottom = if (bar == null) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else 0.dp
            Endpaper(
                marble, seed,
                modifier = Modifier.fillMaxWidth().height(paperHeight).drawWithContent {
                    val page = pageTop()
                    if (page <= 0f) return@drawWithContent
                    drawContent()
                    if (page < size.height) {
                        val edge = PAGE_EDGE.toPx()
                        drawRect(Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground), startY = page - edge, endY = page))
                    }
                }
            )
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = side, end = side, bottom = bottom + 32.dp)
            ) {
                item(contentType = "title") {
                    Column(modifier = Modifier.padding(top = paperHeight)) {
                        if (subtitle != null) {
                            Text(
                                text = subtitle,
                                modifier = Modifier.padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN, bottom = 12.dp),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                content()
            }
            PageScrollbar(state)
            // Once the page has come up to the title, that needs a ground of its own to be read on
            Spacer(
                modifier = Modifier.fillMaxWidth().height(clock + HEAD_HEIGHT + 12.dp).drawBehind {
                    val head = (clock + HEAD_HEIGHT).toPx()
                    val covered = ((paperHeight.toPx() - pageTop()) / (paperHeight.toPx() - head)).coerceIn(0f, 1f)
                    if (covered > 0f) {
                        drawRect(Brush.verticalGradient(0f to ground, head / size.height to ground, 1f to ground.copy(alpha = 0f)), alpha = covered)
                    }
                }
            )
            Row(
                modifier = Modifier.statusBarPaddingIfHidden(showIncognitoStrip).padding(start = 12.dp, top = 8.dp).besideWindowButtons(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BackButton(onBack)
                Box(modifier = Modifier.weight(1f)) { Title(title, fadesTitle) }
                IncognitoButton()
            }
        }
        if (bar != null) {
            Box(
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).navigationBarsPadding(),
                contentAlignment = Alignment.Center
            ) { bar() }
        }
    }
}

/** As high as the way back beside it. */
@Composable
private fun Title(title: String, fades: Boolean) {
    // The first one is there from the start
    val first = remember { title }
    val shown = remember(title) { Animatable(if (fades && title != first) 0f else 1f) }
    LaunchedEffect(shown) { shown.animateTo(1f, tween(300)) }
    Box(
        modifier = Modifier
            .padding(vertical = (48.dp - besideWindowButtonsHeight(48.dp)) / 2)
            .heightIn(min = besideWindowButtonsHeight(48.dp))
            .background(MaterialTheme.colorScheme.background.copy(alpha = .9f), RoundedCornerShape(24.dp))
            .then(if (fades) Modifier.animateContentSize(tween(300)) else Modifier)
            .padding(horizontal = 18.dp, vertical = 6.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = title,
            modifier = Modifier.graphicsLayer { alpha = shown.value }.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            // A second line would cover the page
            autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 24.sp, stepSize = 1.sp),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Keeps the clock readable when a page that begins under it has been scrolled. */
@Composable
fun StatusBarGround(isScrolled: () -> Boolean) {
    val ground = MaterialTheme.colorScheme.background
    val shown by animateFloatAsState(if (isScrolled()) .92f else 0f, label = "status bar")
    Box(modifier = Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).drawBehind { drawRect(ground, alpha = shown) })
}

/** A ground for [BackButton] where the page is scrolled below it: what is read there would be cut by the button. */
@Composable
fun BackButtonGround(showIncognitoStrip: Boolean, isScrolled: () -> Boolean) {
    val ground = MaterialTheme.colorScheme.background
    val clock = if (showIncognitoStrip) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val shown by animateFloatAsState(if (isScrolled()) 1f else 0f, label = "way back")
    Spacer(
        modifier = Modifier.fillMaxWidth().height(clock + HEAD_HEIGHT + 12.dp).drawBehind {
            val head = (clock + HEAD_HEIGHT).toPx()
            if (shown > 0f) drawRect(Brush.verticalGradient(0f to ground, head / size.height to ground, 1f to ground.copy(alpha = 0f)), alpha = shown)
        }
    )
}

/** The way back, on top of whatever a screen begins with. */
@Composable
fun BackButton(onBack: () -> Unit, modifier: Modifier = Modifier) =
    CoverButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.back), onBack, modifier)

/** A button that can be seen on top of anything. */
@Composable
fun CoverButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilledIconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp).padding((48.dp - besideWindowButtonsHeight(48.dp)) / 2),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.background.copy(alpha = .82f),
            contentColor = MaterialTheme.colorScheme.onBackground
        )
    ) {
        Icon(icon, contentDescription = description)
    }
}

/** Wider than its place by [margin] on both sides: as wide as the screen in a list that has margins. */
fun Modifier.fillPast(margin: Dp): Modifier = layout { measurable, constraints ->
    val past = margin.roundToPx()
    val placeable = measurable.measure(
        constraints.copy(minWidth = constraints.maxWidth + past * 2, maxWidth = constraints.maxWidth + past * 2)
    )
    layout(constraints.maxWidth, placeable.height) { placeable.place(-past, 0) }
}

/** The heading of a part of a chapter. */
@Composable
fun ChapterSection(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        modifier = modifier
            .padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN, top = 26.dp, bottom = 4.dp)
            .semantics { heading() },
        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
        fontStyle = FontStyle.Italic,
        color = MaterialTheme.colorScheme.primary
    )
}
