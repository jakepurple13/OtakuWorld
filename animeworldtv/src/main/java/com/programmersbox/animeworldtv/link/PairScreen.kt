package com.programmersbox.animeworldtv.link

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.link.rememberLocalNetworkAccess
import com.programmersbox.animeworldtv.ui.FocusFallback
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import kotlin.time.Duration.Companion.seconds

private const val TAG = "PairScreen"

/** The page with the code that links a phone. */
@Serializable
data object PairPhone : NavKey

/** The server needs a moment when the app comes to the front, or after it has ended by itself. */
private val UNTIL_NO_NETWORK = 3.seconds

/** From the use of a code until the phone is let in. */
private val UNTIL_LINKED = 5.seconds

/** Every code on screen can still be used for so long. */
private val TO_USE_IT = 15.seconds
private val SHOW_LINKED = 3.seconds

// Focus keys
private const val ALLOW = "allow"
private const val NETWORK = "network"
private const val REMOTE = "remote"
private const val CONTINUE = "continue"

private sealed interface PairStep {
    data object Starting : PairStep
    data object NoNetwork : PairStep

    /** @param text holds a secret, so it is only for the QR code */
    class Code(val text: String) : PairStep
    class Linked(val phone: String) : PairStep
}

/**
 * @param onUseRemote for a user who has no phone at hand
 * @param onLinked runs once, a moment after a phone was linked
 * @param forSetup the phone asks at once what to send, instead of only linking
 */
@Composable
fun PairScreen(
    onUseRemote: () -> Unit,
    onLinked: () -> Unit,
    server: LinkServer = koinInject(),
    phones: LinkedPhones = koinInject(),
    forSetup: Boolean = false,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val access = rememberLocalNetworkAccess()
    val memory = rememberTvFocusMemory()
    var step by remember { mutableStateOf<PairStep>(PairStep.Starting) }

    LaunchedEffect(server, phones, lifecycle, access.isAllowed) {
        // Each start of the app starts the server anew, which forgets the code
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (access.isAllowed && step !is PairStep.Linked) server.linkPhone(phones, forSetup) {
                // Coming back without a network, there is nothing new to say until there is one
                if (it !is PairStep.Starting || step !is PairStep.NoNetwork) step = it
            }
        }
    }

    val currentOnLinked by rememberUpdatedState(onLinked)
    var hasLeft by remember { mutableStateOf(false) }
    fun leave() {
        if (!hasLeft) currentOnLinked()
        hasLeft = true
    }

    val shown = step
    if (shown is PairStep.Linked) {
        LaunchedEffect(Unit) {
            delay(SHOW_LINKED)
            leave()
        }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxSize()
            .padding(start = TvSizes.ContentStart, end = TvSizes.SafeX, top = TvSizes.SafeY, bottom = TvSizes.SafeY),
    ) {
        if (access.isAllowed && (shown is PairStep.Starting || shown is PairStep.Code)) {
            QrCode((shown as? PairStep.Code)?.text)
        }
        // Always here, so that a button that stays keeps focus
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val (title, text) = when {
                !access.isAllowed -> "Allow the local network first" to
                    "Android needs your permission before a phone on your Wi-Fi can connect to this TV."

                shown is PairStep.NoNetwork -> "Connect the TV to your network first." to
                    "Your phone finds this TV over your Wi-Fi."

                shown is PairStep.Linked -> "Linked with ${shown.phone}" to null
                else -> "Scan with AnimeWorld on your phone" to
                    "Quick actions, then Scan QR code. Both devices must be on the same Wi-Fi."
            }
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            if (text != null) {
                Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (forSetup && access.isAllowed && (shown is PairStep.Starting || shown is PairStep.Code)) WhatIsSent()
            access.hint?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 12.dp)) {
                val keys = pairKeys(access.isAllowed, shown)
                val fallback = remember { FocusFallback(whileEmpty = "") }
                if (ALLOW in keys) TvButton("Allow", access.ask, Modifier.focusMemory(memory, ALLOW), primary = true)
                if (NETWORK in keys) {
                    TvButton("Network settings", context::openNetworkSettings, Modifier.focusMemory(memory, NETWORK), primary = true)
                }
                if (REMOTE in keys) TvButton("Use remote instead", onUseRemote, Modifier.focusMemory(memory, REMOTE))
                if (CONTINUE in keys) TvButton("Continue", ::leave, Modifier.focusMemory(memory, CONTINUE), primary = true)
                RestoreFocus(
                    memory = memory,
                    keys = keys,
                    // Another button only when the one with focus is gone
                    first = fallback.update(
                        newKeys = keys,
                        last = Snapshot.withoutReadObservation { memory.lastKey },
                        start = keys.first(),
                    ),
                )
            }
        }
    }
}

@Composable
private fun WhatIsSent() = listOf(
    Icons.Default.Extension to "Extensions and repos",
    Icons.Default.Favorite to "Favorites, lists and notes",
    Icons.Default.History to "Watch history and positions",
    Icons.Default.Sync to "Your sync account",
).forEach { (icon, text) ->
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun pairKeys(isAllowed: Boolean, step: PairStep) = when {
    !isAllowed -> listOf(ALLOW, REMOTE)
    step is PairStep.NoNetwork -> listOf(NETWORK, REMOTE)
    step is PairStep.Linked -> listOf(CONTINUE)
    else -> listOf(REMOTE)
}

/** Shows a code for as long as phones can connect, and a new one whenever the last can't be used anymore. Ends with [PairStep.Linked]. */
private suspend fun LinkServer.linkPhone(phones: LinkedPhones, forSetup: Boolean, show: (PairStep) -> Unit) = coroutineScope {
    // Of the codes that were shown. A phone keeps the secret of the one that linked it.
    val secrets = mutableSetOf<String>()
    var codes: Job? = null
    val phone = joined
        // Before the first code, or a fast phone would be missed
        .onSubscription {
            codes = launch {
                openPort.collectLatest { port ->
                    if (port == null) {
                        show(PairStep.Starting)
                        delay(UNTIL_NO_NETWORK)
                        show(PairStep.NoNetwork)
                    }
                    while (port != null) {
                        val invite = invite(forSetup)
                        if (invite == null) {
                            // It has stopped just now, and then the port changes too
                            show(PairStep.Starting)
                            break
                        }
                        secrets += invite.secret
                        show(PairStep.Code(invite.encode()))
                        withTimeoutOrNull(CODE_LIFETIME - TO_USE_IT) {
                            hasInvite.first { !it }
                            delay(UNTIL_LINKED)
                        }
                    }
                }
            }
        }
        .mapNotNull { phones.find(it) }
        .first { it.secret in secrets }
    codes?.cancel()
    show(PairStep.Linked(phone.name))
}

/** Dark on white, with the white border that scanners need. Empty without a [text]. */
@Composable
private fun QrCode(text: String?) {
    Box(
        Modifier
            .background(if (text == null) Color.White.copy(alpha = .07f) else Color.White, RoundedCornerShape(12.dp))
            .padding(20.dp)
            .size(280.dp)
    ) {
        if (text != null) {
            Image(rememberQrCodePainter(text), contentDescription = "QR code", modifier = Modifier.fillMaxSize())
        }
    }
}

private fun Context.openNetworkSettings() {
    // Some TVs have no page of their own for it
    for (page in listOf(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_SETTINGS)) {
        try {
            return startActivity(Intent(page))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No $page", e)
        }
    }
}
