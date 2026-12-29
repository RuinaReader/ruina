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
package org.eu.nl.syu.yareader.ui.screens.settings.sync

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.sync.BookState
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.sync.Place
import org.eu.nl.syu.yareader.sync.SyncQuestionField
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.platform.dayAndTime
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.readingStatusLabelRes
import org.eu.nl.syu.yareader.ui.components.ChapterActions
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Books that have been read on two devices without these knowing of each other: which one is right? */
@Composable
fun SyncQuestionsScreen(showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val state by DeviceSync.current.state.collectAsState()
    // What the user has chosen, by book; the suggestion for all others
    var chosen by rememberSaveable { mutableStateOf(emptyMap<String, String>()) }
    fun choiceFor(question: DeviceSync.Question) = chosen[question.fingerprint]?.takeIf { id -> question.versions.any { it.deviceId == id } } ?: suggestion(question)

    ChapterScreen(
        title = stringResource(Res.string.sync_questions_title),
        subtitle = if (state.questions.isEmpty()) stringResource(Res.string.sync_questions_none) else stringResource(Res.string.sync_questions_description),
        onBack = onBack,
        showIncognitoStrip = showIncognitoStrip,
        bar = if (state.questions.isEmpty()) null else {
            {
                ChapterActions(pluralStringResource(Res.plurals.sync_questions_apply, state.questions.size), onAction = {
                    DeviceSync.current.answerAll(state.questions.associate { it.fingerprint to choiceFor(it) })
                    onBack()
                }, onCancel = onBack)
            }
        }
    ) {
        items(state.questions, key = { it.fingerprint }) { question ->
            Question(question, choiceFor(question)) { chosen = chosen + (question.fingerprint to it) }
        }
    }
}

/** The one that was read last. A book is never removed just because nobody has looked at the question. */
private fun suggestion(question: DeviceSync.Question): String =
    if (SyncQuestionField.Removed in question.fields) question.versions.first { it.isHere }.deviceId
    else question.versions.maxBy { version -> question.fields.maxOf { changedAt(version.book, it) } }.deviceId

private fun changedAt(book: BookState, field: SyncQuestionField): Long = when (field) {
    SyncQuestionField.Position -> book.position.at
    SyncQuestionField.Status -> book.status.at
    SyncQuestionField.Rating -> book.rating.at
    SyncQuestionField.About -> book.about.at
    SyncQuestionField.Removed -> book.removed.at
}

@Composable
private fun Question(question: DeviceSync.Question, chosen: String, onChoose: (String) -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 16.dp).selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = question.title ?: stringResource(Res.string.untitled),
            style = MaterialTheme.typography.titleMedium,
            fontFamily = Literata,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val removal = question.versions.firstOrNull { !it.isHere }?.takeIf { SyncQuestionField.Removed in question.fields }
        if (removal != null) {
            Text(
                text = stringResource(Res.string.sync_question_removed, removal.deviceName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        for (version in question.versions) {
            val isChosen = version.deviceId == chosen
            if (removal != null) {
                Choice(
                    title = stringResource(if (version.isHere) Res.string.sync_question_keep else Res.string.sync_question_remove),
                    lines = listOf(stringResource(if (version.isHere) Res.string.sync_question_keep_summary else Res.string.sync_question_remove_summary)),
                    isChosen = isChosen
                ) { onChoose(version.deviceId) }
            } else {
                Choice(
                    title = if (version.isHere) stringResource(Res.string.sync_question_this_device, version.deviceName) else version.deviceName,
                    lines = describe(version.book, question.fields),
                    isChosen = isChosen
                ) { onChoose(version.deviceId) }
            }
        }
    }
    HorizontalDivider(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun Choice(title: String, lines: List<String>, isChosen: Boolean, onChoose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = isChosen,
        onClick = onChoose,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = if (isChosen) colors.primaryContainer else colors.surfaceContainerLow,
        contentColor = if (isChosen) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(if (isChosen) 2.dp else 1.dp, if (isChosen) colors.primary else colors.outlineVariant)
    ) {
        Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = isChosen, onClick = null)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                for (line in lines) Text(text = line, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Only what the devices don't agree about. */
@Composable
private fun describe(book: BookState, fields: Set<SyncQuestionField>): List<String> {
    val lines = ArrayList<String>()
    if (SyncQuestionField.Position in fields) {
        val place = book.position.value
        lines.add(if (place == null) stringResource(Res.string.sync_question_not_begun) else placeText(place))
        if (place != null && book.position.at > 0) lines.add(stringResource(Res.string.sync_question_last_read, dayAndTime(book.position.at)))
    }
    if (SyncQuestionField.Status in fields) lines.add(stringResource(Res.string.sync_question_status, stringResource(readingStatusLabelRes(book.status.value))))
    if (SyncQuestionField.Rating in fields) {
        val stars = book.rating.value.coerceIn(0, 5)
        lines.add(
            if (stars == 0) stringResource(Res.string.sync_question_no_rating)
            else pluralStringResource(Res.plurals.sync_question_rating, stars, stars)
        )
    }
    if (SyncQuestionField.About in fields) {
        val about = book.about.value
        lines.add(
            listOfNotNull(
                about.title ?: stringResource(Res.string.untitled),
                about.authors.joinToString(", ").ifEmpty { null },
                about.series?.let { series -> about.seriesNumber?.let { "$series $it" } ?: series }
            ).joinToString(" · ")
        )
    }
    return lines
}

/** "51 % · The name of the chapter" */
@Composable
fun placeText(place: Place): String {
    val percent = stringResource(Res.string.sync_percent, (place.percent + 50) / 100)
    return place.chapter?.let { "$percent · $it" } ?: percent
}

/** "3 books don't match", and which. */
@Composable
fun questionsText(questions: List<DeviceSync.Question>): Pair<String, String> =
    pluralStringResource(Res.plurals.sync_questions_waiting, questions.size, questions.size) to questions.mapNotNull { it.title }.joinToString(", ")

/** What a book has here and elsewhere, in one line. */
@Composable
fun differenceText(question: DeviceSync.Question): String {
    val here = question.versions.firstOrNull { it.isHere }
    val there = question.versions.firstOrNull { !it.isHere } ?: return stringResource(Res.string.sync_questions_open)
    if (SyncQuestionField.Removed in question.fields) return stringResource(Res.string.sync_question_removed, there.deviceName)
    if (here != null && SyncQuestionField.Position in question.fields) {
        // Pages can only be compared if the book has the same number of them on both
        val page = here.book.position.value?.pageCounter?.split('/')
        val pageThere = there.book.position.value?.pageCounter?.split('/')
        if (page?.size == 2 && pageThere?.size == 2 && page[1] == pageThere[1] && page[0] != pageThere[0])
            return stringResource(Res.string.sync_difference_pages, page[0].trim(), pageThere[0].trim(), there.deviceName)
    }
    fun percent(book: BookState) = ((book.position.value?.percent ?: 0) + 50) / 100
    if (here != null && SyncQuestionField.Position in question.fields && percent(here.book) != percent(there.book))
        return stringResource(
            Res.string.sync_difference, stringResource(Res.string.sync_percent, percent(here.book)),
            stringResource(Res.string.sync_percent, percent(there.book)), there.deviceName
        )
    return stringResource(Res.string.sync_difference_other, there.deviceName)
}

/** Leads to the questions, from where the user looks first. */
@Composable
fun SyncQuestionsNotice(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val state by DeviceSync.current.state.collectAsState()
    val count = state.questions.size
    if (count == 0) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    ) {
        Column(modifier = Modifier.clickable(role = Role.Button, onClick = onOpen).padding(horizontal = 18.dp, vertical = 14.dp)) {
            val (title, text) = if (count > 1) questionsText(state.questions)
            else (state.questions[0].title ?: stringResource(Res.string.untitled)) to differenceText(state.questions[0])
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontFamily = Literata, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(text = text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** On the open page: another device is somewhere else in this book. */
@Composable
fun ArrivalCard(arrival: DeviceSync.Arrival, onAnswer: (isWanted: Boolean) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.padding(16.dp).widthIn(max = 480.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp
    ) {
        Column(modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
            Text(text = stringResource(Res.string.sync_arrival_title, arrival.deviceName), style = MaterialTheme.typography.titleMedium)
            Text(
                text = placeText(arrival.place),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(modifier = Modifier.align(Alignment.End).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onAnswer(false) }) { Text(stringResource(Res.string.sync_arrival_stay)) }
                Button(onClick = { onAnswer(true) }, shape = MaterialTheme.shapes.small) { Text(stringResource(Res.string.sync_arrival_go)) }
            }
        }
    }
}
