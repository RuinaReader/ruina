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

@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class
)

package org.eu.nl.syu.yareader.ui.components.overview

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collect
import androidx.palette.graphics.Palette
import java.util.concurrent.ConcurrentHashMap
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import androidx.core.graphics.get

data class OverviewActionSpec(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val error: Boolean = false
)

data class OverviewThemeColors(
    val backgroundColor: Int,
    val textColor: Int
)

private data class PaletteCacheKey(
    val bitmapHash: Int,
    val swatchCode: String,
    val brightnessCode: String,
    val isDarkTheme: Boolean
)

private val overviewPaletteCache = ConcurrentHashMap<PaletteCacheKey, OverviewThemeColors>()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OverviewScreen(
    coverColor: Color,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    showIncognitoStrip: Boolean = false,
    isCurrentScreen: Boolean = true,
    onBack: () -> Unit,
    loading: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(start = 16.dp, top = 72.dp, end = 16.dp, bottom = 12.dp),
    topContent: @Composable () -> Unit,
    actionRows: List<List<OverviewActionSpec>> = emptyList(),
    body: LazyListScope.() -> Unit
) {
    PredictiveBackHandler(enabled = isCurrentScreen) { progress ->
        progress.collect { }
        onBack()
    }

    if (loading) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            CircularWavyProgressIndicator()
        }
    } else {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(coverColor)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item { topContent() }
                    if (actionRows.isNotEmpty()) {
                        item { OverviewActionRows(actionRows, contentColor) }
                    }
                    body()
                }

                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarPaddingIfHidden(showIncognitoStrip)
                        .padding(8.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            }
        }
    }
}

@Composable
fun OverviewCoverFrame(
    bitmap: Bitmap?,
    coverColor: Color,
    aspectRatio: Float,
    contentDescription: String,
    modifier: Modifier = Modifier,
    widthFraction: Float = 0.72f,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    fallbackContent: @Composable BoxScope.() -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val frameModifier = modifier
            .fillMaxWidth(widthFraction)
            .aspectRatio(aspectRatio)
            .let { baseModifier ->
                if (onClick != null) {
                    baseModifier.clickable(onClickLabel = onClickLabel, onClick = onClick)
                } else {
                    baseModifier
                }
            }

        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 2.dp,
            modifier = frameModifier
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(coverColor),
                    contentAlignment = Alignment.Center
                ) {
                    fallbackContent()
                }
            }
        }
    }
}

@Composable
fun OverviewDescriptionCard(
    title: String,
    description: String,
    expanded: Boolean,
    emptyText: String = stringResource(R.string.unknown),
    onToggle: () -> Unit,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    coverColor: Color = MaterialTheme.colorScheme.surfaceContainer
) {
    val parsedDescription = remember(description) { Utils.sanitizeHtmlText(description).orEmpty() }
    if (parsedDescription.isBlank()) return

    val context = LocalContext.current
    var isTruncated by remember(parsedDescription) { mutableStateOf(false) }
    val canToggle = expanded || isTruncated

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, color = contentColor)
        OutlinedCard(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .combinedClickable(
                    enabled = canToggle || parsedDescription.isNotBlank(),
                    onClick = { if (canToggle) onToggle() },
                    onLongClick = {
                        val clipboardManager = context.getSystemService(ClipboardManager::class.java)
                        clipboardManager?.setPrimaryClip(ClipData.newPlainText(title, parsedDescription))
                    }
                ),
            colors = CardDefaults.outlinedCardColors(
                containerColor = deriveOverviewCardColor(coverColor),
                contentColor = contentColor
            )
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = parsedDescription.ifBlank { emptyText },
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor,
                    maxLines = if (expanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { layoutResult ->
                        if (!expanded) {
                            isTruncated = layoutResult.hasVisualOverflow
                        }
                    }
                )
                if (canToggle) {
                    Text(
                        text = if (expanded) stringResource(R.string.less) else stringResource(R.string.more),
                        style = MaterialTheme.typography.labelLarge,
                        color = contentColor
                    )
                }
            }
        }
    }
}

@Composable
fun OverviewActionRows(rows: List<List<OverviewActionSpec>>, contentColor: Color = MaterialTheme.colorScheme.onSurface) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { action ->
                    OverviewActionButton(
                        label = action.label,
                        icon = action.icon,
                        onClick = action.onClick,
                        modifier = Modifier.weight(1f),
                        error = action.error,
                        contentColor = contentColor
                    )
                }
            }
        }
    }
}

@Composable
fun OverviewSectionTitle(title: String, subtitle: String? = null, contentColor: Color = MaterialTheme.colorScheme.onSurface) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = contentColor)
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor
            )
        }
    }
}

@Composable
fun OverviewEmptyState(icon: ImageVector, title: String, message: String, contentColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = contentColor)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = title, fontWeight = FontWeight.SemiBold, color = contentColor)
            Text(text = message, color = contentColor)
        }
    }
}

fun deriveThemeColors(
    bitmap: Bitmap,
    swatchCode: String? = null,
    brightnessCode: String? = null,
    isDarkTheme: Boolean = false
): OverviewThemeColors {
    return try {
        val key = PaletteCacheKey(
            bitmapHash = bitmap.hashCode(),
            swatchCode = swatchCode.orEmpty(),
            brightnessCode = brightnessCode.orEmpty(),
            isDarkTheme = isDarkTheme
        )
        overviewPaletteCache[key]?.let { return it }
        val palette = Palette.from(bitmap).generate()

        val isDark = when (brightnessCode ?: SettingsManager.OverviewPaletteBrightness.AUTO.code) {
            SettingsManager.OverviewPaletteBrightness.AUTO.code -> isDarkTheme
            SettingsManager.OverviewPaletteBrightness.LIGHT.code -> false
            SettingsManager.OverviewPaletteBrightness.NORMAL.code -> isDarkTheme
            else -> isDarkTheme
        }

        val swatch = when (swatchCode ?: SettingsManager.OverviewPaletteSwatch.MUTED.code) {
            SettingsManager.OverviewPaletteSwatch.VIBRANT.code -> {
                if (isDark) palette.darkVibrantSwatch else palette.lightVibrantSwatch
            }
            SettingsManager.OverviewPaletteSwatch.DOMINANT.code -> {
                palette.dominantSwatch
            }
            else -> {
                if (isDark) palette.darkMutedSwatch else palette.lightMutedSwatch
            }
        } ?: palette.dominantSwatch ?: palette.vibrantSwatch ?: palette.mutedSwatch

        val colors = if (swatch != null) {
            OverviewThemeColors(swatch.rgb, swatch.bodyTextColor)
        } else {
            deriveAverageThemeColors(bitmap)
        }
        overviewPaletteCache[key] = colors
        colors
    } catch (_: Exception) {
        deriveAverageThemeColors(bitmap)
    }
}

fun clearOverviewPaletteCache() {
    overviewPaletteCache.clear()
}

private fun deriveAverageThemeColors(bitmap: Bitmap): OverviewThemeColors {
    val width = bitmap.width.coerceAtLeast(1)
    val height = bitmap.height.coerceAtLeast(1)
    val sampleW = minOf(width, 24)
    val sampleH = minOf(height, 24)
    var red = 0L
    var green = 0L
    var blue = 0L
    var count = 0L
    for (y in 0 until sampleH) {
        for (x in 0 until sampleW) {
            val pixel = bitmap[(x * width) / sampleW, (y * height) / sampleH]
            red += android.graphics.Color.red(pixel)
            green += android.graphics.Color.green(pixel)
            blue += android.graphics.Color.blue(pixel)
            count++
        }
    }
    val background = if (count == 0L) 0 else android.graphics.Color.rgb((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
    return OverviewThemeColors(background, android.graphics.Color.WHITE)
}

private fun adjustBrightness(color: Int, delta: Float): Int {
    val r = android.graphics.Color.red(color) / 255f
    val g = android.graphics.Color.green(color) / 255f
    val b = android.graphics.Color.blue(color) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val mid = ((max + min) / 2f + delta).coerceIn(0f, 1f)
    val scale = if (max == 0f) 0f else mid / max
    return android.graphics.Color.rgb(
        (r * scale * 255f).toInt().coerceIn(0, 255),
        (g * scale * 255f).toInt().coerceIn(0, 255),
        (b * scale * 255f).toInt().coerceIn(0, 255)
    )
}

private fun deriveOverviewCardColor(coverColor: Color): Color {
    val red = android.graphics.Color.red(coverColor.toArgb()) / 255f
    val green = android.graphics.Color.green(coverColor.toArgb()) / 255f
    val blue = android.graphics.Color.blue(coverColor.toArgb()) / 255f
    val luminance = (0.2126f * red) + (0.7152f * green) + (0.0722f * blue)
    val delta = if (luminance > 0.5f) -0.08f else 0.10f
    return Color(adjustBrightness(coverColor.toArgb(), delta))
}

@Composable
fun OverviewActionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    error: Boolean = false,
    contentColor: Color = MaterialTheme.colorScheme.onSurface
) {
    TextButton(
        onClick = onClick,
        modifier = modifier,
        colors = if (error) {
            ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
        } else {
            ButtonDefaults.textButtonColors(contentColor = contentColor)
        }
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(imageVector = icon, contentDescription = null, tint = if (error) MaterialTheme.colorScheme.error else contentColor)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (error) MaterialTheme.colorScheme.error else contentColor)
        }
    }
}
