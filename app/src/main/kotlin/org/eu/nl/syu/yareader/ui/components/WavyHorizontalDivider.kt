package org.eu.nl.syu.yareader.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
fun WavyHorizontalDivider(
    modifier: Modifier = Modifier,
    waveColor: Color = MaterialTheme.colorScheme.outlineVariant,
    waveLength: Float = 40f,
    waveHeight: Float = 10f
) {
    Canvas(modifier = modifier) {
        val path = Path().apply {
            moveTo(0f, size.height / 2)
            var x = 0f
            while (x < size.width) {
                relativeQuadraticTo(waveLength / 4, -waveHeight, waveLength / 2, 0f)
                relativeQuadraticTo(waveLength / 4, waveHeight, waveLength / 2, 0f)
                x += waveLength
            }
        }
        drawPath(
            path = path,
            color = waveColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}