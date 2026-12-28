package com.programmersbox.anime.shared.link

import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.composables.stateSwapTransition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

private const val TAG = "LinkTvScreen"
internal const val UNKNOWN_PHONE = "This TV doesn't know this phone anymore. Scan its code again."
private const val NOT_REACHABLE = "Not on this Wi-Fi, or the app isn't open"

/** The page with the linked TVs. A code that was scanned is in [TvPairing], because it holds a secret and works once. */
@Serializable
data object LinkTv : NavKey

@Composable
fun LinkTvScreen(
    pairing: TvPairing = koinInject(),
    link: TvLink = koinInject(),
    linkedTvs: LinkedTvs = koinInject(),
    sender: SetupSender = koinInject(),
) {
    val navActions = LocalNavActions.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val access = rememberLocalNetworkAccess()
    val pairingState by pairing.state.collectAsStateWithLifecycle()

    // Null until they are read
    val tvs by remember(linkedTvs) {
        linkedTvs.tvs.catch {
            Log.w(TAG, "The linked TVs can't be read", it)
            emit(emptyList())
        }.flowOn(Dispatchers.IO)
    }.collectAsStateWithLifecycle(null)
    val status by remember(link) { link.status.calm() }.collectAsStateWithLifecycle(link.status.value)
    val openTvs by link.openTvs.collectAsStateWithLifecycle()
    var removing by remember { mutableStateOf<LinkedTv?>(null) }
    val setup by sender.state.collectAsStateWithLifecycle()
    // The ID of the TV
    var settingUp by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(pairingState, access.isAllowed) {
        if (access.isAllowed) pairing.start()
    }
    DisposableEffect(pairing) {
        onDispose { if (activity?.isChangingConfigurations != true) pairing.cancel() }
    }

    LaunchedEffect(pairingState) {
        val linked = pairingState as? PairingState.Linked
        if (linked?.wantsSetup == true) {
            settingUp = linked.tv.deviceId
            pairing.setupOpened()
        }
    }

    var wasKeptOut by remember { mutableStateOf(!access.isAllowed) }
    LaunchedEffect(access.isAllowed) {
        if (access.isAllowed && wasKeptOut) link.searchAgain()
        wasKeptOut = !access.isAllowed
    }

    SettingsScaffold(title = "Link a TV") {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            if (!access.isAllowed) {
                Card(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                        Text(
                            "Your TV is on your local network. Android needs your permission before AnimeWorld can connect to it.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        access.hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        Button(onClick = access.ask) { Text("Allow local network") }
                    }
                }
            }

            AnimatedContent(
                // Allowed, it starts at once
                targetState = pairingState.takeUnless { it is PairingState.Scanned && access.isAllowed } ?: PairingState.Nothing,
                transitionSpec = stateSwapTransition(),
                modifier = Modifier.fillMaxWidth(),
            ) { PairingLine(it, onCancel = pairing::cancel) }

            Button(
                onClick = navActions::scanQrCode,
                enabled = pairingState !is PairingState.Linking,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Scan the code on your TV", modifier = Modifier.padding(start = 8.dp))
            }

            if (tvs?.isEmpty() == true) {
                Text(
                    "No TV is linked yet. Open AnimeWorld on your TV and go to Settings, Account and sync, Linked phones, then " +
                        "Link a phone. The TV shows a code to scan. Both devices must be on the same Wi-Fi.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            tvs.orEmpty().forEach { tv ->
                key(tv.deviceId) {
                    TvCard(
                        name = tv.name,
                        state = stateText(tv, status, openTvs),
                        needsNewCode = isUnknownTo(tv, status),
                        // The TV can go on without the connection
                        canSetUp = isConnectedTo(tv, status) || setup?.tv?.deviceId == tv.deviceId,
                        onSetUp = { settingUp = tv.deviceId },
                        onScan = navActions::scanQrCode,
                        onRemove = { removing = tv },
                    )
                }
            }
        }
    }

    tvs?.find { it.deviceId == settingUp }?.let { tv ->
        SetupSheet(tv, sender, onDismiss = { settingUp = null })
    }

    removing?.let { tv ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${tv.name}?") },
            text = { Text("This phone can't use the TV until you link it again. The TV goes on listing this phone until you remove it there too.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        removing = null
                        scope.launch {
                            try {
                                withContext(NonCancellable + Dispatchers.IO) { linkedTvs.remove(tv.deviceId) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w(TAG, "The TV can't be removed", e)
                            }
                        }
                    }
                ) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PairingLine(state: PairingState, onCancel: () -> Unit) {
    when (state) {
        PairingState.Nothing -> Unit
        is PairingState.Scanned -> Text("Allow the local network to link with ${state.tvName}.")
        is PairingState.Linking -> Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Text("Linking with ${state.tvName}…", modifier = Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text("Cancel") }
        }

        is PairingState.Linked -> Text("Linked with ${state.tv.name}", style = MaterialTheme.typography.titleMedium)
        is PairingState.Failed -> Text(state.message, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun TvCard(
    name: String,
    state: String,
    needsNewCode: Boolean,
    canSetUp: Boolean,
    onSetUp: () -> Unit,
    onScan: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 8.dp, bottom = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Tv, contentDescription = null)
                Column {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        state,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (canSetUp) FilledTonalButton(onClick = onSetUp) { Text("Set up this TV") }
                if (needsNewCode) FilledTonalButton(onClick = onScan) { Text("Scan again") }
                TextButton(onClick = onRemove) { Text("Remove") }
            }
        }
    }
}

private fun isConnectedTo(tv: LinkedTv, status: LinkStatus): Boolean =
    status is LinkStatus.Connected && status.tv.deviceId == tv.deviceId

/** Whether [tv] refused this phone because it doesn't know it anymore. */
internal fun isUnknownTo(tv: LinkedTv, status: LinkStatus): Boolean =
    status is LinkStatus.Refused && status.tv?.deviceId == tv.deviceId && status.why == LinkRefusal.NotPaired

internal fun stateText(tv: LinkedTv, status: LinkStatus, openTvs: List<LinkedTv>): String {
    val isAbout = status.tv?.deviceId == tv.deviceId
    return when {
        isAbout && status is LinkStatus.Connected -> "Connected"
        isAbout && status is LinkStatus.Connecting -> "Connecting…"
        isAbout && status is LinkStatus.Lost -> NOT_REACHABLE
        isUnknownTo(tv, status) -> UNKNOWN_PHONE
        isAbout && status is LinkStatus.Refused -> status.why.explain()
        openTvs.any { it.deviceId == tv.deviceId } -> "Open on this Wi-Fi"
        else -> NOT_REACHABLE
    }
}

/** Without the tries that follow each other while a TV can't be reached. */
internal fun Flow<LinkStatus>.calm(): Flow<LinkStatus> = runningReduce { shown, new ->
    val isTryingAgain = shown is LinkStatus.Lost && new is LinkStatus.Connecting && shown.tv.deviceId == new.tv.deviceId
    if (isTryingAgain) shown else new
}
