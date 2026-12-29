package com.programmersbox.kmpuiviews.presentation.settings.extensions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.programmersbox.jsextensionloader.JsLoadFailure
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.cancel
import otakuworld.kmpuiviews.generated.resources.ext_import_checking
import otakuworld.kmpuiviews.generated.resources.ext_import_confirm
import otakuworld.kmpuiviews.generated.resources.ext_import_extension
import otakuworld.kmpuiviews.generated.resources.ext_import_from_file
import otakuworld.kmpuiviews.generated.resources.ext_import_from_url
import otakuworld.kmpuiviews.generated.resources.ext_import_none_installed
import otakuworld.kmpuiviews.generated.resources.ext_import_replace
import otakuworld.kmpuiviews.generated.resources.ext_import_replace_body
import otakuworld.kmpuiviews.generated.resources.ext_import_replace_other_body
import otakuworld.kmpuiviews.generated.resources.ext_import_replace_other_title
import otakuworld.kmpuiviews.generated.resources.ext_import_replace_title
import otakuworld.kmpuiviews.generated.resources.ext_import_url_label
import otakuworld.kmpuiviews.generated.resources.ext_import_url_title
import otakuworld.kmpuiviews.generated.resources.remove

/** The two ways to import, opened from whatever [anchor] draws. */
@Composable
internal fun ImportMenu(
    onImportFile: () -> Unit,
    onImportUrl: () -> Unit,
    anchor: @Composable (open: () -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        anchor { expanded = true }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.ext_import_from_file)) },
                onClick = {
                    expanded = false
                    onImportFile()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.ext_import_from_url)) },
                onClick = {
                    expanded = false
                    onImportUrl()
                },
            )
        }
    }
}

@Composable
internal fun ImportUrlDialog(onImport: (String) -> Unit, onDismiss: () -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    val isWebLink = url.trim().let { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
    fun submit() {
        onImport(url)
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.ext_import_url_title)) },
        text = {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text(stringResource(Res.string.ext_import_url_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (isWebLink) submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = ::submit, enabled = isWebLink) { Text(stringResource(Res.string.ext_import_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** The progress of a check, or the question it ended with. */
@Composable
internal fun ImportStateDialogs(state: ImportState, onReplace: () -> Unit, onCancel: () -> Unit) {
    when (state) {
        ImportState.Idle -> Unit

        ImportState.Checking -> AlertDialog(
            onDismissRequest = onCancel,
            // A stray tap must not throw away a check that can take half a minute.
            properties = DialogProperties(dismissOnClickOutside = false),
            title = { Text(stringResource(Res.string.ext_import_checking)) },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel)) } },
        )

        is ImportState.ConfirmReplace -> AlertDialog(
            onDismissRequest = onCancel,
            title = {
                val names = state.installed.map { it.name }.distinct()
                Text(
                    if (names == listOf(state.new.name)) stringResource(Res.string.ext_import_replace_title, state.new.name)
                    else stringResource(Res.string.ext_import_replace_other_title, names.joinToString(), state.new.name)
                )
            },
            text = {
                val installed = state.installed.singleOrNull()
                Text(
                    if (installed?.name == state.new.name) stringResource(Res.string.ext_import_replace_body, installed.version, state.new.version)
                    else stringResource(Res.string.ext_import_replace_other_body, state.installed.joinToString(), state.new.toString())
                )
            },
            confirmButton = { TextButton(onClick = onReplace) { Text(stringResource(Res.string.ext_import_replace)) } },
            dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}

/** A script that didn't load at startup. */
@Composable
internal fun ImportFailureRow(failure: JsLoadFailure, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedCard(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(failure.fileName, style = MaterialTheme.typography.titleSmall)
                Text(failure.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            TextButton(onClick = onRemove) { Text(stringResource(Res.string.remove)) }
        }
    }
}

@Composable
internal fun NoExtensionsInstalled(onImportFile: () -> Unit, onImportUrl: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
    ) {
        Text(
            stringResource(Res.string.ext_import_none_installed),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ImportMenu(onImportFile, onImportUrl) { open ->
            Button(onClick = open) { Text(stringResource(Res.string.ext_import_extension)) }
        }
    }
}
