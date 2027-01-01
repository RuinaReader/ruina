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

package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MultiChoiceSegmentedButtonRow
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.image.decodePicture
import org.eu.nl.syu.yareader.image.encodePng
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Quote
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.isOn
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.rememberBookLook
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** @property settings of the page that the quote is from */
class SharedQuote(val quote: Quote, val book: BookInfo, val settings: SRProperties)

/** How a quote is given to others. [code] is saved. */
private enum class QuoteForm(val code: String, val label: StringResource) {
    Paper("paper", Res.string.quote_form_page),
    Cover("cover", Res.string.quote_form_cover),
    Text("text", Res.string.quote_form_text)
}

/** What can be said about a quote. [code] is saved. */
private enum class QuoteDetail(val code: String, val label: StringResource) {
    Title("title", Res.string.title),
    Author("author", Res.string.author),
    Chapter("chapter", Res.string.quote_chapter),
    Page("page", Res.string.quote_page);

    fun isKnown(quote: Quote) = when (this) {
        Title -> quote.title
        Author -> quote.authors
        Chapter -> quote.chapter
        Page -> quote.page
    } != null
}

/** Makes a picture of selected text, as if it was printed on a page of its own, or plain text with its origin. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuoteScreen(shared: SharedQuote, covers: BookCovers?, onSave: (ImageBitmap) -> Unit, onClose: () -> Unit) {
    val app = AppServices.current
    val quote = shared.quote
    val form = remember { mutableStateOf(QuoteForm.entries.find { it.code == app.settings.getString(PropNames.App.QUOTE_FORM) } ?: QuoteForm.Paper) }
    val details = remember {
        val saved = app.settings.getString(PropNames.App.QUOTE_DETAILS)?.split(',')
        mutableStateOf(QuoteDetail.entries.filter { if (saved == null) it == QuoteDetail.Title || it == QuoteDetail.Author else it.code in saved }.toSet())
    }
    var hasLogo by remember { mutableStateOf(app.settings.isOn(PropNames.App.QUOTE_LOGO, true)) }
    fun shows(detail: QuoteDetail) = detail in details.value && detail.isKnown(quote)
    val origin = QuoteOrigin(
        title = quote.title.takeIf { shows(QuoteDetail.Title) },
        author = quote.authors.takeIf { shows(QuoteDetail.Author) },
        place = listOfNotNull(
            quote.chapter.takeIf { shows(QuoteDetail.Chapter) },
            quote.page?.takeIf { shows(QuoteDetail.Page) }?.let { stringResource(Res.string.quote_on_page, it) }
        ).joinToString(" · ").ifEmpty { null }
    )
    val picture = if (form.value == QuoteForm.Text) null else rememberPicture(shared, origin, form.value == QuoteForm.Cover, hasLogo, covers)
    val text = remember(origin.title, origin.author, origin.place) { textOf(quote, origin) }

    val scope = rememberCoroutineScope()
    var isBusy by remember { mutableStateOf(false) }
    fun withPicture(use: suspend (ImageBitmap) -> Unit) {
        val shown = picture ?: return
        isBusy = true
        scope.launch {
            try {
                use(withContext(Dispatchers.Default) { shown.toImage() })
            } finally {
                isBusy = false
            }
        }
    }

    fun withFile(use: (ByteArray) -> Unit) = withPicture { image -> withContext(Dispatchers.Default) { image.encodePng() }?.let(use) }
    val isText = form.value == QuoteForm.Text
    val isReady = !isBusy && (isText || picture != null)
    val sharing = app.sharing

    ChapterScreen(
        title = stringResource(Res.string.quote_share),
        onBack = onClose,
        bar = {
            Row(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)
            ) {
                if (!isText) OutlinedButton(onClick = { withPicture { onSave(it) } }, enabled = isReady, shape = MaterialTheme.shapes.small) {
                    BarLabel(Res.string.save)
                }
                val copy = { if (isText) sharing.copyText(text) else withFile(sharing::copyPicture) }
                if (sharing.canSend) {
                    OutlinedButton(onClick = copy, enabled = isReady, shape = MaterialTheme.shapes.small) { BarLabel(Res.string.selection_copy) }
                    Button(onClick = { if (isText) sharing.sendText(text) else withFile(sharing::sendPicture) }, enabled = isReady, shape = MaterialTheme.shapes.small) {
                        BarLabel(Res.string.share)
                    }
                } else Button(onClick = copy, enabled = isReady, shape = MaterialTheme.shapes.small) { BarLabel(Res.string.selection_copy) }
            }
        }
    ) {
        item(key = "choices") {
            Column(Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    QuoteForm.entries.forEachIndexed { index, choice ->
                        SegmentedButton(
                            selected = form.value == choice,
                            onClick = {
                                form.value = choice
                                app.settings.changeSoon(PropNames.App.QUOTE_FORM to choice.code)
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, QuoteForm.entries.size),
                            label = { ChoiceLabel(choice.label) }
                        )
                    }
                }
                val known = QuoteDetail.entries.filter { it.isKnown(quote) }
                if (known.isNotEmpty()) MultiChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    known.forEachIndexed { index, detail ->
                        SegmentedButton(
                            checked = detail in details.value,
                            onCheckedChange = { isShown ->
                                details.value = if (isShown) details.value + detail else details.value - detail
                                app.settings.changeSoon(PropNames.App.QUOTE_DETAILS to details.value.joinToString(",") { it.code })
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, known.size),
                            icon = {},
                            label = { ChoiceLabel(detail.label) }
                        )
                    }
                }
                if (!isText) LabeledSwitch(stringResource(Res.string.quote_logo), hasLogo) {
                    hasLogo = it
                    app.settings.changeSoon(PropNames.App.QUOTE_LOGO to if (it) "1" else "0")
                }
            }
        }
        item(key = "quote") {
            Box(Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 16.dp), contentAlignment = Alignment.TopCenter) {
                if (isText) SelectionContainer(Modifier.fillMaxWidth()) { Text(text, style = MaterialTheme.typography.bodyLarge) }
                else picture?.let { shown ->
                    Surface(Modifier.widthIn(max = 460.dp).fillMaxWidth(), shape = RectangleShape, shadowElevation = 6.dp) {
                        Canvas(Modifier.fillMaxWidth().aspectRatio(shown.width / shown.height.toFloat()).semantics { contentDescription = text }) { shown.draw(this) }
                    }
                } ?: Spacer(Modifier)
            }
        }
    }
}

@Composable
private fun BarLabel(text: StringResource) =
    Text(stringResource(text), Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1)

@Composable
private fun ChoiceLabel(text: StringResource) = Text(stringResource(text), maxLines = 1, overflow = TextOverflow.Ellipsis)

private fun textOf(quote: Quote, origin: QuoteOrigin): String = listOfNotNull(
    quote.text,
    listOfNotNull(origin.title, origin.author, origin.place).joinToString(", ").ifEmpty { null }?.let { "— $it" }
).joinToString("\n\n")

/** @return null until its parts are there */
@Composable
private fun rememberPicture(shared: SharedQuote, origin: QuoteOrigin, isOnCover: Boolean, hasLogo: Boolean, covers: BookCovers?): QuotePicture? {
    val cover = if (isOnCover) rememberBookLook(shared.book, covers, COVER_PIXELS).value else null
    val colors = cover?.colors
    val picture by produceState<QuotePicture?>(null, shared, origin.title, origin.author, origin.place, isOnCover, hasLogo, cover) {
        if (isOnCover && colors == null) return@produceState
        value = withContext(Dispatchers.Default) {
            val app = AppServices.current
            val font = app.pageFont(shared.settings.getProperty(PropNames.Engine.PROP_FONT_FACE, ""))
            val look = if (colors == null) paperOf(shared.settings, font)
            else QuoteLook(Color(colors.ground(.55f, .17f)), Color(0xFFF4EEE2), null, false, font)
            QuotePicture(shared.quote, origin, cover?.cover?.takeIf { origin.title != null || origin.author != null }, look, app.printedText, if (hasLogo) readLogo() else null)
        }
    }
    return picture
}

private suspend fun readLogo(): QuoteLogo {
    suspend fun lines(name: String) = Res.readBytes("files/$name").decodeToString().lines().filter { it.isNotEmpty() }
    fun path(data: String) = PathParser().parsePathString(data).toPath()
    val mark = Path()
    for (line in lines("ruina_mark.txt")) mark.addPath(path(line))
    val name = Path()
    for (line in lines("ruina_name.txt")) name.addPath(path(line.substringAfter('\t')), Offset(line.substringBefore('\t').toFloat(), 0f))
    // Next to the book it is as high as the pages
    name.transform(Matrix().apply { scale(y = NAME_HEIGHT) })
    return QuoteLogo(mark, name)
}

/** The paper of the page. */
private fun paperOf(settings: SRProperties, font: FontFamily): QuoteLook {
    fun color(name: String, otherwise: Int) = Color(settings.getColor(name, otherwise) or (0xFF shl 24))
    val backgrounds = AppServices.current.pageBackgrounds
    val background = backgrounds.find(settings.getProperty(PropNames.App.BACKGROUND_IMAGE, ""))
    return QuoteLook(
        ground = color(PropNames.Engine.PROP_BACKGROUND_COLOR, 0xFFFFFF),
        ink = color(PropNames.Engine.PROP_FONT_COLOR, 0),
        texture = backgrounds.read(background)?.let { decodePicture(it, TEXTURE_PIXELS) },
        isTiled = background.tiled,
        font = font
    )
}

private const val NAME_HEIGHT = .62f
private const val COVER_PIXELS = 220
private const val TEXTURE_PIXELS = 1080
