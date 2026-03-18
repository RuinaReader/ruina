package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R

@Composable
fun ReaderGoSheet(
    currentPage: Int,
    pageCount: Int,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onJumpToPage: (Int) -> Unit
) {
    val safePageCount = pageCount.coerceAtLeast(1)
    val safeCurrentPage = currentPage.coerceIn(1, safePageCount)
    var sliderPage by remember(safeCurrentPage, safePageCount) { mutableFloatStateOf(safeCurrentPage.toFloat()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.action_goto),
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = stringResource(R.string.go_panel_page_pos, safeCurrentPage, safePageCount),
            style = MaterialTheme.typography.bodyMedium
        )

        Slider(
            value = sliderPage,
            onValueChange = { sliderPage = it },
            valueRange = 1f..safePageCount.toFloat(),
            onValueChangeFinished = {
                onJumpToPage(sliderPage.toInt().coerceIn(1, safePageCount))
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = onPrevChapter, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.action_chapter_prev))
            }
            Button(onClick = onNextChapter, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.action_chapter_next))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = onPrevPage, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.action_pageup))
            }
            Button(onClick = onNextPage, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.action_pagedown))
            }
        }
    }
}
