/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import java.util.Properties
import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.engine.EngineDocument
import org.eu.nl.syu.yareader.engine.EngineInput
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.image.pictureAllocator
import org.eu.nl.syu.yareader.image.toImageBitmap
import org.eu.nl.syu.yareader.reader.ReaderCommand
import org.eu.nl.syu.yareader.settings.PropNames.Engine
import org.eu.nl.syu.yareader.settings.ReadingDefaults
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN

private val previewLog = SRLog.create("typography-preview")

private const val PREVIEW_XHTML = """<?xml version="1.0" encoding="utf-8"?>
<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.1//EN" "http://www.w3.org/TR/xhtml11/DTD/xhtml11.dtd">
<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="en" lang="en">
<head><title></title><style type="text/css">
body { margin: 0; padding: 0; }
p { text-align: justify; text-indent: 0; margin: 0; }
</style></head>
<body>
<p>“To be fair,” Ava said, “five difficult waffles before Tuesday is a fine start.” The kitchen had seen better days, and worse flour.</p>
</body>
</html>"""

private val PREVIEW_KEYS = listOf(
    Engine.PROP_FONT_FACE,
    Engine.PROP_FONT_BASE_WEIGHT,
    Engine.PROP_FONT_KERNING_ENABLED,
    Engine.PROP_FONT_SHAPING,
    Engine.PROP_FONT_HINTING,
    Engine.PROP_FONT_ANTIALIASING,
    Engine.PROP_FONT_GAMMA,
    Engine.PROP_FLOATING_PUNCTUATION,
    Engine.PROP_TEXTLANG_HYPHENATION_ENABLED,
    Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED,
    Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT,
    Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT,
    Engine.PROP_INTERLINE_SPACE,
    Engine.PROP_GENERIC_SERIF_FONT_FACE,
    Engine.PROP_GENERIC_SANS_SERIF_FONT_FACE,
    Engine.PROP_GENERIC_CURSIVE_FONT_FACE,
    Engine.PROP_GENERIC_FANTASY_FONT_FACE,
    Engine.PROP_GENERIC_MONOSPACE_FONT_FACE,
    Engine.PROP_FALLBACK_FONT_FACES,
)

/** Live sample rendered by the real reader engine with the user's current typography settings. */
@Composable
fun TypographyPreview(properties: SRProperties, modifier: Modifier = Modifier) {
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLow
    val fgColor = MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current
    val snapshotKey = remember(properties, bgColor, fgColor) {
        buildString {
            for (k in PREVIEW_KEYS) append(k).append('=').append(properties.getProperty(k).orEmpty()).append(';')
            append("bg=").append(bgColor.toArgb()).append(";fg=").append(fgColor.toArgb())
        }
    }

    var doc by remember { mutableStateOf<EngineDocument?>(null) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        var alive = true
        var created: EngineDocument? = null
        BackgroundThread.postBackground {
            try {
                val engineDoc = ReaderEngines.active.createDocument()
                engineDoc.createDocView()
                engineDoc.createDefaultDocument("", "")
                val mode = ReaderEngines.active.defaultRenderingMode
                engineDoc.processCommand(ReaderCommand.DCMD_SET_INTERNAL_STYLES, 1)
                engineDoc.processCommand(ReaderCommand.DCMD_SET_DOC_FONTS, 1)
                engineDoc.processCommand(ReaderCommand.DCMD_SET_TEXT_FORMAT, 1)
                engineDoc.processCommand(ReaderCommand.DCMD_SET_REQUESTED_DOM_VERSION, mode.domVersion)
                engineDoc.processCommand(ReaderCommand.DCMD_SET_RENDER_BLOCK_RENDERING_FLAGS, mode.blockRenderingFlags)
                val bytes = PREVIEW_XHTML.toByteArray(Charsets.UTF_8)
                val ok = engineDoc.loadDocument(EngineInput.InMemory(bytes), "preview.xhtml", metadataOnly = false)
                if (!ok || !alive) {
                    engineDoc.recycle()
                    if (!ok) failed = true
                    return@postBackground
                }
                created = engineDoc
                doc = engineDoc
            } catch (e: Throwable) {
                previewLog.debug("preview unavailable: ${e.message}")
                failed = true
            }
        }
        onDispose {
            alive = false
            val toClose = created ?: doc
            doc = null
            if (toClose != null) BackgroundThread.postBackground { runCatching { toClose.recycle() } }
        }
    }

    if (failed) return

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        val widthPx = with(density) { (maxWidth - 16.dp).roundToPx() }.coerceAtLeast(120)
        val fontSizePx = with(density) { 17.dp.roundToPx() }.coerceIn(14, 48)
        // Quotes hang into this margin; the engine knows only some widths
        val padPx = ReadingDefaults.nearestMargin(with(density) { 8.dp.roundToPx() })
        val dpi = (96f * density.density).roundToInt().coerceAtLeast(96)

        val currentDoc = doc
        LaunchedEffect(currentDoc, snapshotKey, widthPx) {
            val target = currentDoc ?: return@LaunchedEffect
            val rendered = runCatching {
                BackgroundThread.await {
                    val props = buildPreviewProps(properties, fontSizePx, padPx, dpi, bgColor.toArgb(), fgColor.toArgb())
                    target.resize(widthPx, widthPx)
                    target.applySettings(props)
                    target.requestRender()
                    // As high as its text, whatever the font and the width
                    val height = (target.getPositionProps(null)?.fullHeight ?: 0).coerceIn(1, widthPx)
                    val picture = pictureAllocator.allocate(widthPx, height) ?: return@await null
                    target.resize(widthPx, height)
                    target.requestRender()
                    if (!target.renderPage(picture)) return@await null
                    picture.toImageBitmap()
                }
            }.getOrNull()
            if (rendered != null) image = rendered
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = bgColor,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            val picture = image
            if (picture == null) {
                Spacer(Modifier.height(96.dp))
            } else {
                Image(
                    bitmap = picture,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 14.dp).fillMaxWidth().height(with(density) { picture.height.toDp() })
                )
            }
        }
    }
}

private fun buildPreviewProps(
    source: SRProperties,
    fontSizePx: Int,
    padPx: Int,
    dpi: Int,
    bgArgb: Int,
    fgArgb: Int,
): Properties = Properties().apply {
    val bgHex = "0x%06X".format(bgArgb and 0xFFFFFF)
    val fgHex = "0x%06X".format(fgArgb and 0xFFFFFF)
    for (k in PREVIEW_KEYS) {
        val v = source.getProperty(k)
        if (!v.isNullOrEmpty()) setProperty(k, v)
    }
    setProperty(Engine.PROP_FONT_SIZE, fontSizePx.toString())
    setProperty(Engine.PROP_PAGE_MARGIN_LEFT, padPx.toString())
    setProperty(Engine.PROP_PAGE_MARGIN_RIGHT, padPx.toString())
    setProperty(Engine.PROP_PAGE_MARGIN_TOP, "0")
    setProperty(Engine.PROP_PAGE_MARGIN_BOTTOM, "0")
    setProperty(Engine.PROP_BACKGROUND_COLOR, bgHex)
    setProperty(Engine.PROP_FONT_COLOR, fgHex)
    setProperty(Engine.PROP_STATUS_LINE, "0")
    setProperty(Engine.PROP_LANDSCAPE_PAGES, "1")
    setProperty(Engine.PROP_PAGE_VIEW_MODE, "0")
    setProperty(Engine.PROP_RENDER_DPI, dpi.toString())
    setProperty(Engine.PROP_FONT_KERNING_ENABLED, source.getProperty(Engine.PROP_FONT_KERNING_ENABLED) ?: "1")
    setProperty(Engine.PROP_FONT_SHAPING, source.getProperty(Engine.PROP_FONT_SHAPING) ?: "2")
    setProperty(Engine.PROP_FONT_HINTING, source.getProperty(Engine.PROP_FONT_HINTING) ?: "0")
    setProperty(Engine.PROP_FONT_ANTIALIASING, source.getProperty(Engine.PROP_FONT_ANTIALIASING) ?: "2")
    setProperty(Engine.PROP_FONT_GAMMA, source.getProperty(Engine.PROP_FONT_GAMMA) ?: "1.0")
    setProperty(Engine.PROP_FLOATING_PUNCTUATION, source.getProperty(Engine.PROP_FLOATING_PUNCTUATION) ?: "1")
    setProperty(Engine.PROP_TEXTLANG_HYPHENATION_ENABLED, source.getProperty(Engine.PROP_TEXTLANG_HYPHENATION_ENABLED) ?: "1")
    setProperty(Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED, source.getProperty(Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED) ?: "1")
}
