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

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.screens.library.Endpaper
import org.eu.nl.syu.yareader.ui.theme.LocalMarble

/** The space beside the text of a chapter. What goes from edge to edge brings its own. */
internal val CHAPTER_MARGIN = 28.dp

/** Lines that are longer are hard to follow, and a switch would be far away from what it is for. */
private val CHAPTER_WIDTH = 680.dp

/**
 * A screen that is a list below a title: it begins like the chapter of a book, under marbled paper,
 * and scrolls as a whole.
 *
 * @param marble the colours of the paper: those of a book, on a screen that is about it.
 * @param bar stays at the bottom, for the buttons that end what is done here.
 * @param isTitleOnMarble puts the title beside the way back, for a screen that begins with a picture.
 */
@Composable
internal fun ChapterScreen(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    showIncognitoStrip: Boolean = false,
    marble: IntArray? = LocalMarble.current,
    seed: Float = 2f,
    state: LazyListState = rememberLazyListState(),
    bar: (@Composable () -> Unit)? = null,
    isTitleOnMarble: Boolean = false,
    content: LazyListScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val side = max(0.dp, (maxWidth - CHAPTER_WIDTH) / 2)
            val bottom = if (bar == null) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else 0.dp
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = side, end = side, bottom = bottom + 32.dp)
            ) {
                item(contentType = "title") {
                    if (isTitleOnMarble) TitleOnMarble(title, side, marble, seed, Modifier.statusBarPaddingIfHidden(showIncognitoStrip))
                    else ChapterTitle(title, subtitle, side, marble, seed)
                }
                content()
            }
            if (!showIncognitoStrip) StatusBarGround { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0 }
            BackButton(onBack, Modifier.statusBarPaddingIfHidden(showIncognitoStrip).padding(start = 12.dp, top = 8.dp))
        }
        if (bar != null) {
            Box(
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).navigationBarsPadding(),
                contentAlignment = Alignment.Center
            ) { bar() }
        }
    }
}

@Composable
private fun ChapterTitle(title: String, subtitle: String?, side: Dp, marble: IntArray?, seed: Float) {
    Column(modifier = Modifier.padding(bottom = 12.dp)) {
        Endpaper(
            marble, seed,
            modifier = Modifier
                .fillPast(side)
                .fillMaxWidth()
                .height(118.dp + WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
        )
        Text(
            text = title,
            modifier = Modifier.padding(horizontal = CHAPTER_MARGIN).semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                modifier = Modifier.padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN, top = 6.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TitleOnMarble(title: String, side: Dp, marble: IntArray?, seed: Float, modifier: Modifier) {
    Box(Modifier.fillPast(side)) {
        Endpaper(marble, seed, modifier = Modifier.fillMaxWidth().height(118.dp + WindowInsets.statusBars.asPaddingValues().calculateTopPadding()))
        // As high as the way back, and as far from it as that is from the edge
        Box(
            modifier
                .padding(start = 68.dp, end = 12.dp, top = 8.dp)
                .heightIn(min = 48.dp)
                .background(MaterialTheme.colorScheme.background.copy(alpha = .9f), CircleShape)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

/** Keeps the clock readable when a page that begins under it has been scrolled. */
@Composable
internal fun StatusBarGround(isScrolled: () -> Boolean) {
    val ground = MaterialTheme.colorScheme.background
    val shown by animateFloatAsState(if (isScrolled()) .92f else 0f, label = "status bar")
    Box(modifier = Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).drawBehind { drawRect(ground, alpha = shown) })
}

/** The way back, on top of whatever a screen begins with. */
@Composable
internal fun BackButton(onBack: () -> Unit, modifier: Modifier = Modifier) =
    CoverButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onBack, modifier)

/** A button that can be seen on top of anything. */
@Composable
internal fun CoverButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilledIconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.background.copy(alpha = .82f),
            contentColor = MaterialTheme.colorScheme.onBackground
        )
    ) {
        Icon(icon, contentDescription = description)
    }
}

/** Wider than its place by [margin] on both sides: as wide as the screen in a list that has margins. */
internal fun Modifier.fillPast(margin: Dp): Modifier = layout { measurable, constraints ->
    val past = margin.roundToPx()
    val placeable = measurable.measure(
        constraints.copy(minWidth = constraints.maxWidth + past * 2, maxWidth = constraints.maxWidth + past * 2)
    )
    layout(constraints.maxWidth, placeable.height) { placeable.place(-past, 0) }
}

/** The heading of a part of a chapter. */
@Composable
internal fun ChapterSection(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        modifier = modifier
            .padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN, top = 28.dp, bottom = 6.dp)
            .semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary
    )
}
