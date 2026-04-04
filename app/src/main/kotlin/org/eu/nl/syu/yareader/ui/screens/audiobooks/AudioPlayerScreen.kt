package org.eu.nl.syu.yareader.ui.screens.audiobooks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import coil.compose.AsyncImage
import org.eu.nl.syu.yareader.viewmodel.AudioPlayerViewModel

@Composable
fun AudioPlayerScreen(
    bookId: Long,
    onClose: () -> Unit,
    viewModel: AudioPlayerViewModel = viewModel()
) {
    val isPlaying by viewModel.isPlaying.collectAsState()
    val position by viewModel.positionMs.collectAsState()
    val duration by viewModel.durationMs.collectAsState()
    val audiobook by viewModel.currentAudiobook.collectAsState()

    LaunchedEffect(bookId) {
        viewModel.connect()
        viewModel.loadAudiobook(bookId)
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(text = "Audiobook player")
        Card(colors = CardDefaults.cardColors()) {
            AsyncImage(
                model = audiobook?.coverUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(220.dp)
            )
        }
        Slider(value = position.toFloat(), onValueChange = { viewModel.seekTo(it.toLong()) }, valueRange = 0f..duration.coerceAtLeast(1L).toFloat())
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            IconButton(onClick = { viewModel.previousChapter() }) { Icon(Icons.Outlined.SkipPrevious, contentDescription = null) }
            IconButton(onClick = { if (isPlaying) viewModel.pause() else viewModel.play() }) {
                Icon(if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, contentDescription = null)
            }
            IconButton(onClick = { viewModel.nextChapter() }) { Icon(Icons.Outlined.SkipNext, contentDescription = null) }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = "Close handled by navigation")
    }
}
