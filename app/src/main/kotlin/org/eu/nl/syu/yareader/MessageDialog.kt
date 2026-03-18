/*
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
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

package org.eu.nl.syu.yareader

import android.app.Activity
import android.app.Dialog
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.ui.theme.YAReaderTheme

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
    private var mMessageId: Int = 0
    private var mTitleId: Int = 0
    private val mButtons: ArrayList<ButtonRecord> = ArrayList()
    private var mOptions: ArrayList<String>? = null
    private var mOptionValues: ArrayList<Boolean>? = null
    private var mInputTextMode = false
    private var mInputHelperText: String? = null
    private var mInputHelperTextId: Int = 0
    private var mInputPlaceholder: String? = null
    private var mInputText: String? = null

    constructor(title: String, message: String? = null) : this() {
        mMessage = message
        mTitle = title
    }

    constructor(titleId: Int, messageId: Int = 0) : this() {
        mMessageId = messageId
        mTitleId = titleId
    }

    fun setMessage(message: String): MessageDialog {
        mMessage = message
        mMessageId = 0
        return this
    }

    fun setMessage(messageId: Int): MessageDialog {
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

    fun setInputTextMode(promptId: Int): MessageDialog {
        mMessageId = promptId
        mMessage = null
        mInputTextMode = true
        return this
    }

    fun setInputHelperText(helperText: String): MessageDialog {
        mInputHelperText = helperText
        mInputHelperTextId = 0
        return this
    }

    fun setInputHelperText(helperTextId: Int): MessageDialog {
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

    private fun runButtonAction(button: StandardButtons) {
        mButtons.firstOrNull { it.type == button }?.runnable?.run()
    }

    fun showDialog(context: Context) {
        if (context !is Activity) {
            return
        }

        val dialog = Dialog(context)
        var onCancelRunnable: Runnable? = null
        val buttons = if (mButtons.isNotEmpty()) mButtons.toList() else listOf(ButtonRecord(StandardButtons.Ok))
        for (button in buttons) {
            if (button.type == StandardButtons.Cancel) {
                onCancelRunnable = button.runnable
                break
            }
        }

        dialog.setOnCancelListener { onCancelRunnable?.run() }
        dialog.setCancelable(true)
        val buttonRecords = if (mButtons.isNotEmpty()) mButtons.toList() else listOf(ButtonRecord(StandardButtons.Ok))
        dialog.setContentView(
            ComposeView(context).apply {
                setContent {
                    YAReaderTheme {
                        MessageDialogContent(
                            title = mTitle ?: run { if (0 != mTitleId) context.getString(mTitleId) else null },
                            message = mMessage ?: run { if (0 != mMessageId) context.getString(mMessageId) else null },
                            buttons = buttonRecords,
                            options = mOptions.orEmpty(),
                            optionValues = mOptionValues,
                            inputMode = mInputTextMode,
                            inputHelperText = mInputHelperText ?: run { if (0 != mInputHelperTextId) context.getString(mInputHelperTextId) else null },
                            inputPlaceholder = mInputPlaceholder,
                            initialInputText = mInputText.orEmpty(),
                            onInputTextChange = { mInputText = it },
                            onOptionChanged = { index, checked ->
                                mOptionValues?.set(index, checked)
                            },
                            onButtonClick = { button ->
                                buttonRecords.firstOrNull { it.type == button }?.runnable?.run()
                                dialog.dismiss()
                            },
                        )
                    }
                }
            }
        )
        dialog.show()
    }

}

@Composable
private fun MessageDialogContent(
    title: String?,
    message: String?,
    buttons: List<MessageDialog.ButtonRecord>,
    options: List<String>,
    optionValues: ArrayList<Boolean>?,
    inputMode: Boolean,
    inputHelperText: String?,
    inputPlaceholder: String?,
    initialInputText: String,
    onInputTextChange: (String) -> Unit,
    onOptionChanged: (Int, Boolean) -> Unit,
    onButtonClick: (MessageDialog.StandardButtons) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            title?.let {
                Text(text = it, style = MaterialTheme.typography.headlineSmall)
            }
            message?.let {
                Text(text = it, style = MaterialTheme.typography.bodyMedium)
            }

            if (options.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEachIndexed { index, option ->
                        val checked = remember { mutableStateOf(optionValues?.getOrNull(index) ?: false) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = checked.value,
                                onCheckedChange = { isChecked ->
                                    checked.value = isChecked
                                    onOptionChanged(index, isChecked)
                                }
                            )
                            Spacer(modifier = Modifier.padding(4.dp))
                            Text(text = option)
                        }
                    }
                }
            }

            if (inputMode) {
                var textValue by remember { mutableStateOf(TextFieldValue(initialInputText)) }
                OutlinedTextField(
                    value = textValue,
                    onValueChange = {
                        textValue = it
                        onInputTextChange(it.text)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = inputPlaceholder?.let { { Text(text = it) } },
                    supportingText = inputHelperText?.let { { Text(text = it) } }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                buttons.forEach { button ->
                    Button(onClick = { onButtonClick(button.type) }) {
                        Text(text = when (button.type) {
                            MessageDialog.StandardButtons.Ok -> stringResource(android.R.string.ok)
                            MessageDialog.StandardButtons.Cancel -> stringResource(android.R.string.cancel)
                            MessageDialog.StandardButtons.Yes -> stringResource(R.string.yes)
                            MessageDialog.StandardButtons.Continue -> stringResource(R.string.continue_)
                            MessageDialog.StandardButtons.No -> stringResource(R.string.no)
                            MessageDialog.StandardButtons.Close -> stringResource(R.string.close)
                            MessageDialog.StandardButtons.Apply -> stringResource(R.string.apply)
                            MessageDialog.StandardButtons.Reset -> stringResource(R.string.reset)
                        })
                    }
                }
            }
        }
    }
}
