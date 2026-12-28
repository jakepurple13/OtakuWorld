package com.programmersbox.anime.shared.cast

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.anime.shared.link.LinkedTv
import com.programmersbox.anime.shared.link.OpenTv
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val SEARCH_TIME = 8.seconds

/** Nobody can have compared the number sooner. */
private val COMPARE_TIME = 1.seconds

/** A click that comes sooner is the second one of a double click on the TV. */
private val DOUBLE_CLICK = 500.milliseconds

/**
 * The panel that lists the open TVs, and links a new one by its number. It searches the network for as long as it [isOpen], and
 * closing hangs up.
 *
 * @param onPick with a linked TV that was clicked, or with one that was just linked
 * @param onDismiss the user has cancelled
 * @param isOpen false while it fades out: it still shows what it did, but does nothing anymore. It can't be opened again
 */
@Composable
fun TvPicker(tv: DesktopTv, onPick: (LinkedTv) -> Unit, onDismiss: () -> Unit, isOpen: Boolean = true) {
    LaunchedEffect(Unit) { tv.link.readAgain() }
    val linkedTvs by tv.link.openTvs.collectWhile(isOpen, tv.link.openTvs.value)
    // Until the link has noticed it, a TV that was just linked is in both
    val newTvs = tv.link.newTvs.collectWhile(isOpen, tv.link.newTvs.value).value
        .filter { new -> linkedTvs.none { it.deviceId == new.deviceId } }
    val isUnreadable by tv.link.isUnreadable.collectWhile(isOpen, tv.link.isUnreadable.value)
    val hasNetwork = tv.addresses.collectWhile(isOpen, null).value?.isNotEmpty()
    val isSearching = hasNetwork != false && linkedTvs.isEmpty() && newTvs.isEmpty()
    var isLate by remember(isSearching) { mutableStateOf(false) }
    LaunchedEffect(isSearching) {
        delay(SEARCH_TIME)
        isLate = true
    }

    var linking by remember { mutableStateOf<Linking?>(null) }
    val currentOnPick by rememberUpdatedState(onPick)
    LaunchedEffect(linking, isOpen) {
        val current = linking?.takeIf { isOpen } ?: return@LaunchedEffect
        tv.match(current.tv, current::compare).fold(
            onSuccess = { currentOnPick(it) },
            onFailure = { current.step = LinkStep.Failed(it.message.orEmpty()) },
        )
    }

    val current = linking
    val step = current?.step
    // What had the focus is gone with the last step. Here it presses nothing, and Esc still arrives
    val focus = remember { FocusRequester() }
    LaunchedEffect(current, step) {
        focus.requestFocus()
    }

    Surface(
        modifier = Modifier
            .width(330.dp)
            .onKeyEvent { event -> (event.type == KeyEventType.KeyDown && event.key == Key.Escape).also { if (it) onDismiss() } }
            .focusRequester(focus)
            .focusable(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
    ) {
        Column(
            Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                current != null && step != null -> LinkingContent(
                    tv = current.tv,
                    step = step,
                    // It can have another address by now
                    onRetry = { linking = Linking(newTvs.find { it.deviceId == current.tv.deviceId } ?: current.tv) },
                    onCancel = onDismiss,
                )

                hasNetwork == false -> Heading("No local network", "Connect this computer to the same network as your TV.")
                isUnreadable -> Heading("Play on", "The linked TVs on this computer can't be read.")
                linkedTvs.isNotEmpty() || newTvs.isNotEmpty() -> {
                    Heading("Play on", "TVs with AnimeWorld open")
                    TvList(linkedTvs, newTvs, onPick, onLink = { linking = Linking(it) })
                }

                isLate -> {
                    Heading(
                        "No TV found",
                        "Open AnimeWorld on your TV. The computer and the TV must be on the same network. A VPN or a firewall can hide the TV.",
                    )
                    Progress("Still searching…")
                }

                else -> {
                    Heading("Play on", "TVs with AnimeWorld open")
                    Progress("Searching…")
                }
            }
        }
    }
}

/** Keeps the last value once the panel closes. */
@Composable
private fun <T> Flow<T>.collectWhile(isOpen: Boolean, initial: T): State<T> = produceState(initial, this, isOpen) {
    if (isOpen) collect { value = it }
}

/** One try to link [tv]. */
@Stable
private class Linking(val tv: OpenTv) {
    var step by mutableStateOf<LinkStep>(LinkStep.Connecting)

    /** Until the user says yes. */
    suspend fun compare(number: String): Boolean {
        val yes = CompletableDeferred<Unit>()
        step = LinkStep.Compare(number) {
            step = LinkStep.Confirm(number)
            yes.complete(Unit)
        }
        try {
            yes.await()
        } finally {
            // The TV has hung up: the number is worth nothing anymore
            if (!yes.isCompleted) step = LinkStep.Connecting
        }
        return true
    }
}

private sealed interface LinkStep {
    data object Connecting : LinkStep
    class Compare(val number: String, val onMatch: () -> Unit) : LinkStep

    /** Now the TV's user has to say yes. */
    class Confirm(val number: String) : LinkStep
    class Failed(val message: String) : LinkStep
}

@Composable
private fun ColumnScope.TvList(linked: List<LinkedTv>, new: List<OpenTv>, onPick: (LinkedTv) -> Unit, onLink: (OpenTv) -> Unit) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.heightIn(max = 300.dp).weight(1f, fill = false),
    ) {
        items(linked, key = { it.deviceId }) { TvRow(it.name, "AnimeWorld TV", { onPick(it) }, Modifier.animateItem()) }
        items(new, key = { it.deviceId }) { TvRow(it.name, "AnimeWorld TV, not linked yet", { onLink(it) }, Modifier.animateItem()) }
    }
}

@Composable
private fun TvRow(name: String, about: String, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier.fillMaxWidth().heightIn(min = 58.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Default.Tv, contentDescription = null)
            Column {
                NetworkText(name, MaterialTheme.typography.bodyLarge)
                Text(about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LinkingContent(tv: OpenTv, step: LinkStep, onRetry: () -> Unit, onCancel: () -> Unit) {
    NetworkText("Link ${tv.name}", MaterialTheme.typography.titleMedium)
    Text(
        when (step) {
            LinkStep.Connecting -> "One moment…"
            is LinkStep.Compare -> "Check that the TV shows this number."
            is LinkStep.Confirm -> "Now press Link on the TV."
            is LinkStep.Failed -> step.message
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (step !is LinkStep.Failed) Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
        when (step) {
            is LinkStep.Compare -> Number(step.number)
            is LinkStep.Confirm -> Number(step.number)
            else -> CircularProgressIndicator(Modifier.size(28.dp))
        }
    }
    var isSettled by remember { mutableStateOf(false) }
    LaunchedEffect(tv) {
        delay(DOUBLE_CLICK)
        isSettled = true
    }
    // Cancel stays where it is, so that a second click on It matches doesn't press it
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        if (step is LinkStep.Compare) {
            var canAnswer by remember(step) { mutableStateOf(false) }
            LaunchedEffect(step) {
                delay(COMPARE_TIME)
                canAnswer = true
            }
            Button(onClick = step.onMatch, enabled = canAnswer) { Text("It matches") }
        }
        if (step is LinkStep.Failed) Button(onClick = onRetry) { Text("Try again") }
        FilledTonalButton(onClick = { if (isSettled) onCancel() }) { Text("Cancel") }
    }
}

@Composable
private fun Heading(title: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Progress(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Anybody in the network can have written it, so it never takes more than its line. */
@Composable
private fun NetworkText(text: String, style: TextStyle) =
    Text(text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clipToBounds())

@Composable
private fun Number(number: String) = Text(
    number.chunked(3).joinToString(" "),
    style = MaterialTheme.typography.displayMedium.copy(fontSize = 44.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
    color = MaterialTheme.colorScheme.primary,
    maxLines = 1,
)
