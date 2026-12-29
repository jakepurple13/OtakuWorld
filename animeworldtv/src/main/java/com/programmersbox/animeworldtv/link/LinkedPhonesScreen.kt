package com.programmersbox.animeworldtv.link

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.ui.FocusFallback
import com.programmersbox.animeworldtv.ui.KeepFocusInView
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

private const val TAG = "LinkedPhonesScreen"

/** A phone's key has a prefix, so it can't be this one. */
private const val LINK = "link"

private fun rowKey(phone: LinkedPhone) = "phone:${phone.id}"

/** The page with the phones and computers that may control this TV. */
@Serializable
data object LinkedPhonesKey : NavKey

/** Null until they are read. */
@Composable
internal fun LinkedPhones.collectPhones(): List<LinkedPhone>? {
    val phones by remember(this) {
        phones.catch {
            Log.w(TAG, "The linked phones can't be read", it)
            emit(emptyList())
        }.flowOn(Dispatchers.IO)
    }.collectAsState(null)
    return phones
}

@Composable
fun LinkedPhonesScreen(linkedPhones: LinkedPhones = koinInject(), server: LinkServer = koinInject()) {
    val navActions = LocalNavActions.current
    val scope = rememberCoroutineScope()
    val memory = rememberTvFocusMemory()
    val connected by server.connected.collectAsState()
    val loaded = linkedPhones.collectPhones()
    val phones = loaded.orEmpty()
    var opened by remember { mutableStateOf<LinkedPhone?>(null) }

    fun remove(phone: LinkedPhone) {
        scope.launch {
            try {
                withContext(NonCancellable + Dispatchers.IO) { linkedPhones.remove(phone.id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "The phone can't be removed", e)
            }
        }
    }

    // Nothing until then, or the list would open at the bottom, where "Link a phone" is
    val keys = remember(loaded) { if (loaded == null) emptyList() else phones.map(::rowKey) + LINK }
    val listState = rememberLazyListState()

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(top = TvSizes.SafeY)) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(start = TvSizes.ContentStart, end = TvSizes.SafeX, bottom = 8.dp),
            ) {
                Text("Linked devices", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    if (loaded?.isEmpty() == true) "No device is linked yet. A linked phone or computer can play on this TV and type for it. A phone can also set it up."
                    else "These devices can play on this TV and type for it. A phone can also set it up.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (loaded != null) {
                KeepFocusInView(listState, memory, keys)
                LazyColumn(
                    state = listState,
                    // The top leaves room for a focused row to grow
                    contentPadding = PaddingValues(
                        start = TvSizes.ContentStart,
                        end = TvSizes.SafeX,
                        top = 4.dp,
                        bottom = TvSizes.SafeY,
                    ),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(phones, key = ::rowKey) { phone ->
                        TvRow(
                            title = phone.name,
                            detail = if (phone.id in connected) "Connected" else "Not connected",
                            leading = Icons.Default.Devices,
                            onClick = { opened = phone },
                            modifier = Modifier.animateItem().focusMemory(memory, rowKey(phone)),
                        )
                    }
                    item(key = LINK) {
                        TvRow(
                            title = "Link a phone",
                            detail = "Shows a code to scan",
                            leading = Icons.Default.Add,
                            onClick = { navActions.navigate(PairPhone) },
                            modifier = Modifier.animateItem().focusMemory(memory, LINK),
                        )
                    }
                }
            }
        }

        TvPanel(
            visible = opened != null,
            title = opened?.name.orEmpty(),
            subtitle = "Without the link, this device can't use the TV until you link it again.",
            items = opened?.let { phone ->
                listOf(
                    // First, so that pressing OK too often does nothing
                    TvPanelItem("keep", "Cancel", icon = Icons.Default.Close) {},
                    TvPanelItem("remove", "Remove this device", icon = Icons.Default.Delete) { remove(phone) },
                )
            }.orEmpty(),
            onDismiss = { opened = null },
        )
    }

    val fallback = remember { FocusFallback(whileEmpty = LINK) }
    RestoreFocus(
        memory = memory,
        keys = keys,
        first = fallback.update(
            newKeys = keys,
            // Unobserved, or every focus move would run this page again
            last = Snapshot.withoutReadObservation { memory.lastKey },
            start = keys.firstOrNull() ?: LINK,
        ),
    )
}
