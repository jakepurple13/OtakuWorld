package com.programmersbox.anime.shared.link

import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.utils.composables.stateSwapTransition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "SetupSheet"

/** Chooses what to send to [tv], and shows how far it is. Closing it stops nothing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupSheet(tv: LinkedTv, sender: SetupSender, onDismiss: () -> Unit) {
    val state by sender.state.collectAsStateWithLifecycle()
    val close = {
        sender.forget()
        onDismiss()
    }
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        AnimatedContent(
            targetState = state,
            contentKey = { it != null },
            transitionSpec = stateSwapTransition(),
        ) { shown ->
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                // Another TV can still be at it
                Text("Set up ${shown?.tv?.name ?: tv.name}", style = MaterialTheme.typography.titleLarge)
                if (shown == null) {
                    Choices(sender) { parts, password -> sender.send(tv, parts, password) }
                } else {
                    Progress(shown, sender::sendPassword, onAgain = sender::forget, onClose = close)
                }
            }
        }
    }
}

@Composable
private fun Choices(sender: SetupSender, onSend: (Set<SetupPart>, String) -> Unit) {
    val read by produceState<Result<SetupContents>?>(null) {
        value = try {
            Result.success(withContext(Dispatchers.IO) { sender.contents() })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "This phone can't be read: ${e::class.simpleName}")
            Result.failure(e)
        }
    }
    val result = read ?: return LinearProgressIndicator(Modifier.fillMaxWidth())
    val contents = result.getOrNull() ?: return Text(NOT_READ, color = MaterialTheme.colorScheme.error)

    var off by rememberSaveable { mutableStateOf(emptySet<SetupPart>()) }
    // Not saved with the page
    var password by remember { mutableStateOf("") }
    val parts = SetupPart.entries.filter { it !in off && (it != SetupPart.Sync || contents.account != null) }.toSet()

    @Composable
    fun Part(part: SetupPart, name: String, description: String) = PartSwitch(
        name = name,
        description = description,
        isOn = part in parts,
        onChange = { off = if (it) off - part else off + part },
    )

    Text(
        "Choose what to send. Nothing is deleted on the TV.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    with(contents) {
        Part(SetupPart.Extensions, "Extensions and repos", "${extensions.size of "extension"}, ${repos.size of "repo"}")
        Part(
            SetupPart.Library,
            "Favorites, lists and notes",
            "${favorites of "favorite"}, ${lists of "list"}, ${notes of "note"}",
        )
        Part(
            SetupPart.History,
            "Watch history and positions",
            "${episodes of "episode"} watched, ${continueWatching.size} to continue",
        )
        account?.let { Part(SetupPart.Sync, "Your sync account", it.email) }
    }
    AnimatedVisibility(SetupPart.Sync in parts) {
        PasswordField(password, onChange = { password = it }, note = "The TV signs in with it. It isn't saved.")
    }
    Button(
        onClick = { onSend(parts, if (SetupPart.Sync in parts) password else "") },
        enabled = parts.isNotEmpty() && (SetupPart.Sync !in parts || password.isNotEmpty()),
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Send") }
}

@Composable
private fun PasswordField(password: String, onChange: (String) -> Unit, note: String) = OutlinedTextField(
    value = password,
    onValueChange = onChange,
    label = { Text("Password of your sync account") },
    supportingText = { Text(note) },
    singleLine = true,
    visualTransformation = PasswordVisualTransformation(),
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
    modifier = Modifier.fillMaxWidth(),
)

private infix fun Int.of(noun: String) = if (this == 1) "1 $noun" else "$this ${noun}s"

@Composable
private fun PartSwitch(name: String, description: String, isOn: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = isOn, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = isOn, onCheckedChange = null)
    }
}

@Composable
private fun Progress(state: SendState, sendPassword: suspend (String) -> Boolean, onAgain: () -> Unit, onClose: () -> Unit) {
    val steps = when (val phase = state.phase) {
        SendPhase.Preparing -> {
            Text("Getting everything ready…")
            LinearProgressIndicator(Modifier.fillMaxWidth())
            KeepOpen()
            emptyList()
        }

        is SendPhase.Sending -> {
            Text("Sending…")
            LinearProgressIndicator(progress = { phase.fraction }, modifier = Modifier.fillMaxWidth())
            KeepOpen()
            emptyList()
        }

        is SendPhase.Working -> {
            Text(if (phase.steps.needPassword) "The TV needs your password again." else "The TV has everything. It goes on without this phone.")
            phase.steps
        }

        is SendPhase.Over -> phase.steps
        is SendPhase.Failed -> {
            Text(phase.message, color = MaterialTheme.colorScheme.error)
            emptyList()
        }
    }
    steps.forEach { StepRow(it) }
    if (state.phase is SendPhase.Working && steps.needPassword) NewPassword(sendPassword)

    val hasFailed = state.phase is SendPhase.Failed || !state.isUnderWay && steps.any { it.status == SetupStatus.Failed }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
        if (hasFailed) TextButton(onClick = onAgain) { Text("Try again") }
        Button(onClick = onClose) { Text("Close") }
    }
}

/** The TV has everything else, so only this is sent. */
@Composable
private fun NewPassword(send: suspend (String) -> Boolean) {
    val scope = rememberCoroutineScope()
    // Not saved with the page
    var password by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var notSent by remember { mutableStateOf(false) }
    PasswordField(
        password = password,
        onChange = { password = it },
        note = if (notSent) "It didn't get to the TV. Try again." else "The TV signs in with it. It isn't saved.",
    )
    Button(
        onClick = {
            sending = true
            scope.launch {
                notSent = !send(password)
                sending = false
            }
        },
        enabled = password.isNotEmpty() && !sending,
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Sign in") }
}

@Composable
private fun KeepOpen() = Text(
    "You can close this, but keep AnimeWorld open until everything is sent.",
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun StepRow(step: SetupStep) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        val size = Modifier.size(24.dp)
        when (step.status) {
            SetupStatus.Waiting -> Icon(Icons.Default.Schedule, contentDescription = "Waiting", modifier = size)
            SetupStatus.Running -> CircularProgressIndicator(strokeWidth = 2.dp, modifier = size)
            SetupStatus.Done -> Icon(Icons.Default.Check, "Done", size, MaterialTheme.colorScheme.primary)
            SetupStatus.NeedsYou if step.kind == SetupKind.Sync ->
                Icon(Icons.Default.Key, contentDescription = "Needs your password", modifier = size)

            SetupStatus.NeedsYou -> Icon(Icons.Default.Tv, contentDescription = "Continue on the TV", modifier = size)
            SetupStatus.Failed -> Icon(Icons.Default.ErrorOutline, "Failed", size, MaterialTheme.colorScheme.error)
        }
        Column {
            Text(
                when (step.kind) {
                    SetupKind.Backup -> "Your data"
                    SetupKind.Continue -> "Continue watching"
                    SetupKind.Extensions -> "Extensions and repos"
                    SetupKind.Sync -> "Your sync account"
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            step.detail?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
