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

package org.eu.nl.syu.yareader.ui.screens.settings.extensions

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.extensions.ExtensionHook
import org.eu.nl.syu.yareader.extensions.ExtensionHosts
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.extensions.ExtensionManifest
import org.eu.nl.syu.yareader.extensions.ExtensionOffer
import org.eu.nl.syu.yareader.extensions.ExtensionPermission
import org.eu.nl.syu.yareader.extensions.ExtensionPlace
import org.eu.nl.syu.yareader.extensions.InstalledExtension
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val log = SRLog.create("ExtensionsScreen")

internal enum class ExtensionAbility(val labelRes: StringResource) {
    NETWORK(Res.string.extension_ability_network),
    SEE_SELECTION(Res.string.extension_ability_selection),
    SEE_BOOK(Res.string.extension_ability_book),
    SPEECH(Res.string.extension_ability_speech),
    CLIPBOARD(Res.string.extension_ability_clipboard),
    SHARE(Res.string.extension_ability_share),
    LINKS(Res.string.extension_ability_links),
    BOOKS(Res.string.extension_ability_books),
    TICKETS(Res.string.extension_ability_tickets)
}

internal fun ExtensionManifest.abilities(): List<ExtensionAbility> = buildList {
    val hasSelection = actions.any { ExtensionPlace.SELECTION in it.places }
    val hasBookAccess = hasSelection || ExtensionHook.DECRYPT in hooks || actions.any {
        ExtensionPlace.READER_MENU in it.places || ExtensionPlace.BOOK in it.places
    }
    // First, as it decides what all the others mean
    if (ExtensionPermission.NETWORK in permissions) add(ExtensionAbility.NETWORK)
    if (hasSelection) add(ExtensionAbility.SEE_SELECTION)
    if (hasBookAccess) add(ExtensionAbility.SEE_BOOK)
    if (ExtensionHook.SPEECH in hooks) add(ExtensionAbility.SPEECH)
    if (ExtensionPermission.CLIPBOARD in permissions) add(ExtensionAbility.CLIPBOARD)
    if (ExtensionPermission.SHARE in permissions) add(ExtensionAbility.SHARE)
    if (ExtensionPermission.LINKS in permissions) add(ExtensionAbility.LINKS)
    if (ExtensionPermission.BOOKS in permissions) add(ExtensionAbility.BOOKS)
    if (ExtensionHook.FULFILL in hooks) add(ExtensionAbility.TICKETS)
}

@Composable
internal fun ExtensionManifest.versionAndAuthorText(): String {
    val cleanAuthor = author?.takeIf { it.isNotBlank() }
    return if (cleanAuthor != null) {
        stringResource(Res.string.extension_version_author, version, cleanAuthor)
    } else {
        version
    }
}

@Composable
internal fun ExtensionAbilitiesList(
    manifest: ExtensionManifest,
    previous: ExtensionManifest?,
    modifier: Modifier = Modifier
) {
    val abilities = remember(manifest) { manifest.abilities() }
    val previousAbilities = remember(previous) { previous?.abilities()?.toSet().orEmpty() }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (abilities.isEmpty()) {
            Text(
                text = stringResource(Res.string.extension_ability_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            abilities.forEach { ability ->
                AbilityRow(
                    text = stringResource(ability.labelRes),
                    isNew = previous != null && ability !in previousAbilities,
                    isStrong = ability == ExtensionAbility.NETWORK
                )
            }
        }
        val hasNetwork = ExtensionPermission.NETWORK in manifest.permissions
        val noteRes = when {
            hasNetwork -> Res.string.extension_internet_note
            ExtensionPermission.LINKS in manifest.permissions -> Res.string.extension_no_internet_links_note
            else -> Res.string.extension_no_internet_note
        }
        Text(
            text = stringResource(noteRes),
            style = if (hasNetwork) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
            color = if (hasNetwork) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
        // All others are a part of the first
        val canContactAny = ExtensionHosts.ANY in manifest.hosts
        val hosts = if (canContactAny) setOf(ExtensionHosts.ANY) else manifest.hosts
        hosts.forEach { host ->
            val isAny = host == ExtensionHosts.ANY
            AbilityRow(
                text = if (isAny) stringResource(Res.string.extension_host_any) else hostText(host),
                isNew = previous != null && host !in previous.hosts,
                isStrong = isAny,
                color = if (isAny) MaterialTheme.colorScheme.error else Color.Unspecified
            )
        }
        val downloads = when {
            canContactAny -> emptySet()
            ExtensionHosts.ANY in manifest.downloads -> setOf(ExtensionHosts.ANY)
            else -> manifest.downloads
        }
        if (downloads.isNotEmpty()) {
            Text(text = stringResource(Res.string.extension_downloads_note), style = MaterialTheme.typography.bodyMedium)
            downloads.forEach { host ->
                AbilityRow(
                    text = if (host == ExtensionHosts.ANY) stringResource(Res.string.extension_download_any) else hostText(host),
                    isNew = previous != null && host !in previous.downloads,
                    isStrong = false
                )
            }
        }
        if (hasNetwork && ExtensionPermission.LINKS in manifest.permissions && ExtensionHosts.ANY !in manifest.hosts) {
            Text(
                text = stringResource(Res.string.extension_internet_links_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun hostText(host: String): String = when {
    host == ExtensionHosts.FROM_TICKET -> stringResource(Res.string.extension_host_ticket)
    host.startsWith(ExtensionHosts.BELOW) -> stringResource(Res.string.extension_host_below, host.removePrefix(ExtensionHosts.BELOW))
    else -> host
}

@Composable
private fun AbilityRow(text: String, isNew: Boolean, isStrong: Boolean, color: Color = Color.Unspecified) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "• $text",
            modifier = Modifier.weight(1f, fill = false),
            color = color,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isStrong) FontWeight.Bold else null
        )
        if (isNew) {
            Surface(
                shape = MaterialTheme.shapes.extraSmall,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            ) {
                Text(
                    text = stringResource(Res.string.extension_ability_new),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
internal fun ExtensionsScreen(
    showIncognitoStrip: Boolean,
    onOpen: (extensionId: String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val manager = remember(context) { ExtensionManager.get(context) }
    val extensions by manager.extensions.collectAsState()

    var isPickerOpen by remember { mutableStateOf(false) }
    val installer: ExtensionInstallViewModel = viewModel()
    val step by installer.step.collectAsState()

    val pickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        isPickerOpen = false
        if (uri != null) installer.read(uri)
    }

    fun openFilePicker() {
        if (isPickerOpen || step != null) return
        isPickerOpen = true
        try {
            // .yarx has no standard MIME type, so accept any file.
            pickerLauncher.launch(arrayOf("*/*"))
        } catch (e: ActivityNotFoundException) {
            isPickerOpen = false
            log.warn("No file picker available", e)
            installer.fail(Res.string.extension_error_no_picker_title, Res.string.extension_error_no_picker_message)
        }
    }

    val asking = step as? ExtensionInstallViewModel.Step.Asking
    AnimatedContent(
        targetState = asking?.offer,
        transitionSpec = {
            val side = if (targetState != null) 1 else -1
            slideInHorizontally(tween(220)) { it * side } togetherWith slideOutHorizontally(tween(220)) { -it * side }
        },
        label = "extension offer"
    ) { offer ->
        if (offer != null) {
            ExtensionOfferPage(offer, asking?.isInstalling == true, showIncognitoStrip, installer::install, installer::cancel)
        } else {
            ExtensionList(extensions, isPickerOpen || step != null, showIncognitoStrip, ::openFilePicker, onOpen, manager::setEnabled, onBack)
        }
    }

    when (val current = step) {
        // The offer has a page of its own
        null, is ExtensionInstallViewModel.Step.Asking -> Unit
        is ExtensionInstallViewModel.Step.Reading -> AlertDialog(
            onDismissRequest = installer::cancel,
            properties = DialogProperties(dismissOnClickOutside = false),
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    Text(
                        text = stringResource(Res.string.extensions_reading_file),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = installer::cancel) { Text(stringResource(Res.string.cancel)) }
            }
        )
        is ExtensionInstallViewModel.Step.Failed -> AlertDialog(
            onDismissRequest = installer::cancel,
            title = { Text(stringResource(current.title)) },
            text = current.message?.let { message ->
                {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(message))
                        current.detail?.let {
                            Text(
                                text = stringResource(Res.string.extension_error_detail, it),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = installer::cancel) { Text(stringResource(Res.string.close)) }
            }
        )
    }
}

@Composable
private fun ExtensionList(
    extensions: List<InstalledExtension>?,
    isInstalling: Boolean,
    showIncognitoStrip: Boolean,
    onInstall: () -> Unit,
    onOpen: (extensionId: String) -> Unit,
    onSetEnabled: (extensionId: String, isEnabled: Boolean) -> Unit,
    onBack: () -> Unit
) {
    ChapterScreen(
        title = stringResource(Res.string.extensions_title),
        onBack = onBack,
        showIncognitoStrip = showIncognitoStrip
    ) {
        if (extensions == null) {
            item(key = "loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            return@ChapterScreen
        }

        item(key = "install") {
            ClickablePreference(
                title = stringResource(Res.string.extensions_install_from_file),
                summary = stringResource(Res.string.extensions_install_from_file_summary),
                enabled = !isInstalling,
                onClick = onInstall
            )
        }

        if (extensions.isEmpty()) {
            item(key = "empty") {
                EmptyExtensionsState(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CHAPTER_MARGIN, vertical = 32.dp)
                )
            }
        } else {
            item(key = "installed_header") {
                ChapterSection(stringResource(Res.string.extensions_installed))
            }
            items(extensions, key = { it.id }) { extension ->
                ExtensionRow(
                    extension = extension,
                    onOpen = { onOpen(extension.id) },
                    onCheckedChange = { enabled -> onSetEnabled(extension.id, enabled) }
                )
            }
        }
    }
}

@Composable
private fun EmptyExtensionsState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Extension,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp)
        )
        Text(
            text = stringResource(Res.string.extensions_empty_title),
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = stringResource(Res.string.extensions_empty_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ExtensionRow(
    extension: InstalledExtension,
    onOpen: () -> Unit,
    onCheckedChange: (Boolean) -> Unit
) {
    val manifest = extension.manifest
    val name = manifest.name.get()
    val meta = manifest.versionAndAuthorText()
    val description = manifest.description?.get()?.takeIf { it.isNotBlank() }
    val toggleDescription = stringResource(Res.string.extension_toggle_cd, name)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(end = CHAPTER_MARGIN),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Keep the info click area separate from the Switch so toggling does not open details.
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(start = CHAPTER_MARGIN, top = 12.dp, bottom = 12.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(text = name, style = MaterialTheme.typography.titleMedium)
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (ExtensionPermission.NETWORK in manifest.permissions) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(Res.string.extension_uses_internet),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        Switch(
            checked = extension.isEnabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = toggleDescription }
        )
    }
}

/** What an extension is and can do, before it is installed. */
@Composable
private fun ExtensionOfferPage(
    offer: ExtensionOffer,
    isInstalling: Boolean,
    showIncognitoStrip: Boolean,
    onConfirm: () -> Unit,
    onBack: () -> Unit
) {
    val manifest = offer.manifest
    val installed = offer.installed
    val name = manifest.name.get()
    val description = manifest.description?.get()?.takeIf { it.isNotBlank() }
    val author = manifest.author?.takeIf { it.isNotBlank() }
    // The id is the same, but it may still be something else
    val isOther = installed != null && (installed.name != manifest.name || installed.author != manifest.author)
    val isReplacing = installed != null && (isOther || installed.version == manifest.version)
    val version = if (installed != null && installed.version != manifest.version) {
        stringResource(Res.string.extension_update_version, installed.version, manifest.version)
    } else {
        stringResource(Res.string.extension_version_only, manifest.version)
    }

    BackHandler(onBack = onBack)
    ChapterScreen(
        title = stringResource(
            when {
                installed == null -> Res.string.extension_install_title
                isReplacing -> Res.string.extension_replace_title
                else -> Res.string.extension_update_title
            },
            installed?.name?.get() ?: name
        ),
        subtitle = listOfNotNull(version, author?.let { stringResource(Res.string.extension_author, it) }).joinToString(" · "),
        onBack = onBack,
        showIncognitoStrip = showIncognitoStrip,
        bar = {
            Row(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(enabled = !isInstalling, onClick = onBack) { Text(stringResource(Res.string.cancel)) }
                Button(enabled = !isInstalling, onClick = onConfirm, shape = MaterialTheme.shapes.small) {
                    if (isInstalling) {
                        CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp).size(16.dp), strokeWidth = 2.dp)
                    }
                    Text(
                        stringResource(
                            when {
                                installed == null -> Res.string.extension_install_button
                                isReplacing -> Res.string.extension_replace_button
                                else -> Res.string.extension_update_button
                            }
                        )
                    )
                }
            }
        }
    ) {
        if (isOther) {
            item(key = "other") { OfferText(stringResource(Res.string.extension_replaced_by, name), isWarning = true) }
        }
        // Not a choice: a button for it could be pressed without reading, and the files would go where the key can
        if (offer.droppedFiles.isNotEmpty()) {
            item(key = "files") {
                val files = offer.droppedFiles.joinToString(", ") { "“${it.title.get()}”" }
                OfferText(stringResource(Res.string.extension_files_dropped, files), isWarning = true)
            }
        }
        item(key = "abilities_header") { ChapterSection(stringResource(Res.string.extension_abilities_heading)) }
        item(key = "abilities") {
            ExtensionAbilitiesList(manifest, installed, Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 4.dp))
        }
        item(key = "trust") {
            HorizontalDivider(Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
            OfferText(stringResource(Res.string.extension_trust_warning))
        }
        // Below what the extension can do, so that a long text can't hide that
        if (description != null) item(key = "description") { OfferText(description) }
    }
}

@Composable
private fun OfferText(text: String, isWarning: Boolean = false) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 6.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = if (isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
}
