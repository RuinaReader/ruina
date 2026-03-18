package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.PhotoSizeSelectActual
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R

data class ImageViewerControlsState(
    val onZoomIn: () -> Unit,
    val onZoom100: () -> Unit,
    val onZoomFit: () -> Unit,
    val onZoomOut: () -> Unit,
    val onClose: () -> Unit
)

@Composable
fun ReaderImageViewerSheet(state: ImageViewerControlsState) {
    Box(
        modifier = Modifier
            .fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = state.onZoomOut, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Filled.ZoomOut,
                        contentDescription = stringResource(R.string.zoom_out_image)
                    )
                }
                Button(onClick = state.onZoomFit, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Filled.FitScreen,
                        contentDescription = stringResource(R.string.zoom_to_fit)
                    )
                }
                Button(onClick = state.onZoom100, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Filled.PhotoSizeSelectActual,
                        contentDescription = stringResource(R.string.zoom_image_100)
                    )
                }
                Button(onClick = state.onZoomIn, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Filled.ZoomIn,
                        contentDescription = stringResource(R.string.zoom_in_image)
                    )
                }
                Button(onClick = state.onClose, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.close_image)
                    )
                }
            }
        }
    }
}