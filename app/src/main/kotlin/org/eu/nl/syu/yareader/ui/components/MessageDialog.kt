/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

package org.eu.nl.syu.yareader.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private data class DialogState(
    val title: String? = null,
    val message: String? = null,
    val buttons: List<Pair<MessageDialog.StandardButtons, Runnable?>> = emptyList(),
    val options: List<String> = emptyList(),
    val optionValues: List<Boolean>? = null,
    val inputMode: Boolean = false,
    val inputHelperText: String? = null,
    val inputPlaceholder: String? = null,
    val initialInputText: String = "",
    val onInputTextChange: ((String) -> Unit)? = null,
    val onOptionChanged: ((Int, Boolean) -> Unit)? = null,
)

private object DialogHost {
    private val _state = MutableStateFlow<DialogState?>(null)
    val state: StateFlow<DialogState?> = _state

    fun show(dialog: DialogState) {
        _state.value = dialog
    }

    fun dismiss() {
        _state.value = null
    }
}

class MessageDialog() {

    enum class StandardButtons {
        Ok,
        Cancel,
        Yes,
        Continue,
        No,
        Close,
        Apply,
        Reset
    }

    internal data class ButtonRecord(val type: StandardButtons) {
        var runnable: Runnable? = null

        constructor(type: StandardButtons, runnable: Runnable?) : this(type) {
            this.runnable = runnable
        }
    }

    private var mMessage: String? = null
    private var mTitle: String? = null
    private var mMessageId: StringResource? = null
    private var mTitleId: StringResource? = null
    private val mButtons: ArrayList<ButtonRecord> = ArrayList()
    private var mOptions: ArrayList<String>? = null
    private var mOptionValues: ArrayList<Boolean>? = null
    private var mInputTextMode = false
    private var mInputHelperText: String? = null
    private var mInputHelperTextId: StringResource? = null
    private var mInputPlaceholder: String? = null
    private var mInputText: String? = null

    constructor(title: String, message: String? = null) : this() {
        mMessage = message
        mTitle = title
    }

    constructor(titleId: StringResource, messageId: StringResource? = null) : this() {
        mMessageId = messageId
        mTitleId = titleId
    }

    fun setMessage(message: String): MessageDialog {
        mMessage = message
        mMessageId = null
        return this
    }

    fun setMessage(messageId: StringResource): MessageDialog {
        mMessageId = messageId
        mMessage = null
        return this
    }

    fun setButton(button: StandardButtons, runnable: Runnable? = null): MessageDialog {
        removeButtonIfExists(button)
        mButtons.add(ButtonRecord(button, runnable))
        return this
    }

    fun addOption(option: String): MessageDialog {
        if (null == mOptions)
            mOptions = ArrayList()
        if (null == mOptionValues)
            mOptionValues = ArrayList()
        mOptions?.add(option)
        mOptionValues?.add(false)
        return this
    }

    val optionValues: Array<Boolean>?
        get() = mOptionValues?.toTypedArray()

    fun setInputTextMode(prompt: String): MessageDialog {
        mMessage = prompt
        mInputTextMode = true
        return this
    }

    fun setInputTextMode(promptId: StringResource): MessageDialog {
        mMessageId = promptId
        mMessage = null
        mInputTextMode = true
        return this
    }

    fun setInputHelperText(helperText: String): MessageDialog {
        mInputHelperText = helperText
        mInputHelperTextId = null
        return this
    }

    fun setInputHelperText(helperTextId: StringResource): MessageDialog {
        mInputHelperTextId = helperTextId
        mInputHelperText = null
        return this
    }

    fun setInputPlaceholder(placeholder: String): MessageDialog {
        mInputPlaceholder = placeholder
        return this
    }

    val inputText: String?
        get() = mInputText

    private fun removeButtonIfExists(button: StandardButtons) {
        var idx = -1
        for (i in mButtons.indices) {
            val btn = mButtons[i]
            if (btn.type == button) {
                idx = i
                break
            }
        }
        if (idx >= 0)
            mButtons.removeAt(idx)
    }

    fun showDialog(context: Context) {
        val title = mTitle ?: mTitleId?.let { textOf(it) }
        val message = mMessage ?: mMessageId?.let { textOf(it) }
        val helperText = mInputHelperText ?: mInputHelperTextId?.let { textOf(it) }
        val buttons = if (mButtons.isNotEmpty()) mButtons.toList() else listOf(ButtonRecord(StandardButtons.Ok))

        DialogHost.show(
            DialogState(
                title = title,
                message = message,
                buttons = buttons.map { it.type to it.runnable },
                options = mOptions.orEmpty(),
                optionValues = mOptionValues?.toList(),
                inputMode = mInputTextMode,
                inputHelperText = helperText,
                inputPlaceholder = mInputPlaceholder,
                initialInputText = mInputText.orEmpty(),
                onInputTextChange = { mInputText = it },
                onOptionChanged = { index, checked -> mOptionValues?.set(index, checked) },
            )
        )
    }

}

@Composable
fun MessageDialogHost() {
    val dialogState by DialogHost.state.collectAsState()

    dialogState?.let { state ->
        AlertDialog(
            onDismissRequest = {
                val cancelBtn = state.buttons.firstOrNull { it.first == MessageDialog.StandardButtons.Cancel }
                cancelBtn?.second?.run()
                DialogHost.dismiss()
            },
            title = state.title?.let { { Text(text = it) } },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    state.message?.let {
                        Text(text = it, style = MaterialTheme.typography.bodyMedium)
                    }

                    if (state.options.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.options.forEachIndexed { index, option ->
                                val checked = remember { mutableStateOf(state.optionValues?.getOrNull(index) ?: false) }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = checked.value,
                                        onCheckedChange = { isChecked ->
                                            checked.value = isChecked
                                            state.onOptionChanged?.invoke(index, isChecked)
                                        }
                                    )
                                    Spacer(modifier = Modifier.padding(4.dp))
                                    Text(text = option)
                                }
                            }
                        }
                    }

                    if (state.inputMode) {
                        var textValue by remember { mutableStateOf(TextFieldValue(state.initialInputText)) }
                        LaunchedEffect(Unit) {
                            state.onInputTextChange?.invoke(state.initialInputText)
                        }
                        OutlinedTextField(
                            value = textValue,
                            onValueChange = {
                                textValue = it
                                state.onInputTextChange?.invoke(it.text)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = state.inputPlaceholder?.let { { Text(text = it) } },
                            supportingText = state.inputHelperText?.let { { Text(text = it) } }
                        )
                    }
                }
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    state.buttons.forEach { (type, runnable) ->
                        TextButton(onClick = {
                            runnable?.run()
                            DialogHost.dismiss()
                        }) {
                            Text(text = when (type) {
                                MessageDialog.StandardButtons.Ok -> stringResource(Res.string.ok)
                                MessageDialog.StandardButtons.Cancel -> stringResource(Res.string.cancel)
                                MessageDialog.StandardButtons.Yes -> stringResource(Res.string.yes)
                                MessageDialog.StandardButtons.Continue -> stringResource(Res.string.continue_)
                                MessageDialog.StandardButtons.No -> stringResource(Res.string.no)
                                MessageDialog.StandardButtons.Close -> stringResource(Res.string.close)
                                MessageDialog.StandardButtons.Apply -> stringResource(Res.string.apply)
                                MessageDialog.StandardButtons.Reset -> stringResource(Res.string.reset)
                            })
                        }
                    }
                }
            },
        )
    }
}
