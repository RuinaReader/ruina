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

package org.eu.nl.syu.yareader.ui.screens.reader

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.viewmodel.AudioPlayerViewModel

@Composable
fun AudiobookChaptersScreen(
    viewModel: AudioPlayerViewModel,
    onChapterClick: (Int) -> Unit
) {
    val queue by viewModel.queue.collectAsState()
    val currentChapterIndex by viewModel.currentChapterIndex.collectAsState()

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        itemsIndexed(queue) { index, chapter ->
            val isPlaying = index == currentChapterIndex
            ListItem(
                headlineContent = {
                    Text(
                        text = chapter.title,
                        fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                supportingContent = {
                    Text(text = chapter.artist ?: "Unknown Artist", maxLines = 1)
                },
                trailingContent = {
                    val duration = DateUtils.formatElapsedTime(chapter.durationMs / 1000)
                    Text(text = duration, style = MaterialTheme.typography.bodySmall)
                },
                colors = ListItemDefaults.colors(
                    containerColor = if (isPlaying) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.clickable {
                    viewModel.seekToChapter(index)
                    viewModel.play()
                    onChapterClick(index)
                }
            )
            HorizontalDivider()
        }
    }
}

@Composable
fun AudioPlayerScreen(
    viewModel: AudioPlayerViewModel,
    onBackClick: () -> Unit
) {
    val isPlaying by viewModel.isPlaying.collectAsState()
    val positionMs by viewModel.positionMs.collectAsState()
    val durationMs by viewModel.durationMs.collectAsState()
    val currentAudiobook by viewModel.currentAudiobook.collectAsState()
    val queue by viewModel.queue.collectAsState()
    val currentChapterIndex by viewModel.currentChapterIndex.collectAsState()
    val isBuffering by viewModel.isBuffering.collectAsState()

    val currentChapter = queue.getOrNull(currentChapterIndex)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .aspectRatio(1f)
                .padding(vertical = 32.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AudioFile,
                contentDescription = null,
                modifier = Modifier.size(80.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        Text(
            text = currentChapter?.title ?: "No Chapter Loaded",
            style = MaterialTheme.typography.headlineMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = currentAudiobook?.title ?: "Unknown Audiobook",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(32.dp))

        Slider(
            value = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()) else 0f,
            onValueChange = { percent -> viewModel.seekTo((percent * durationMs).toLong()) },
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(DateUtils.formatElapsedTime(positionMs / 1000), style = MaterialTheme.typography.labelMedium)
            Text(DateUtils.formatElapsedTime(durationMs / 1000), style = MaterialTheme.typography.labelMedium)
        }

        Spacer(modifier = Modifier.height(32.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { viewModel.previousChapter() }) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous Chapter")
            }
            IconButton(onClick = { viewModel.seekBy(-10000) }) { // Rewind 10s
                Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10 seconds")
            }

            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) {
                        if (isPlaying) viewModel.pause() else viewModel.play()
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isBuffering) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            IconButton(onClick = { viewModel.seekBy(30000) }) { // Fast Forward 30s
                Icon(Icons.Rounded.Forward30, contentDescription = "Forward 30 seconds")
            }
            IconButton(onClick = { viewModel.nextChapter() }) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next Chapter")
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}
