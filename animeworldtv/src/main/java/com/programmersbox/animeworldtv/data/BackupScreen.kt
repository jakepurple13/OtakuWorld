package com.programmersbox.animeworldtv.data

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Usb
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.animeworldtv.account.AccountPage
import com.programmersbox.animeworldtv.downloads.sizeText
import com.programmersbox.animeworldtv.settings.InfoRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SwitchRow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
data object BackupKey : NavKey

@Composable
fun BackupScreen(places: BackupPlaces = koinInject(), work: BackupWork = koinInject(), settings: NewSettingsHandling = koinInject()) {
    val all by places.places.collectAsStateWithLifecycle()
    val state by work.state.collectAsStateWithLifecycle()
    var off by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val keys = BackupParts.keys - off.toSet()
    val privateRepos by remember(settings) { settings.customUrls.map { links -> links.count(::mayHaveLogin) } }.collectAsStateWithLifecycle(0)
    AccountPage(
        title = "Back up",
        text = "Uninstalling the app deletes the backups on this TV and on its USB drives. One on your phone stays. " +
            "Anybody who can open the file sees your lists and what you watched.",
        rows = buildList {
            if (all.isEmpty()) add(InfoRow("looking", "Looking for drives…"))
            all.forEach { place ->
                val task = BackupTask.Save(place.key)
                add(
                    OpenRow(
                        key = place.key,
                        title = "Save to ${place.name}",
                        detail = state.messageFor(task) ?: when {
                            keys.isEmpty() -> "Turn on what to save first"
                            place is BackupPlace.Drive -> "${sizeText(place.drive.freeBytes)} free"
                            else -> "The phone asks where to save it"
                        },
                        icon = place.icon,
                        value = "Saving…".takeIf { state.running == task },
                        busy = state.running != null,
                        announces = true,
                    ) { if (keys.isNotEmpty()) work.save(place, keys) }
                )
            }
            if (all.none { it is BackupPlace.Phone }) add(
                InfoRow(
                    key = "phone",
                    title = "On your phone",
                    detail = "Open AnimeWorld on a linked phone. To link one, choose “Link a TV” in its settings.",
                    icon = Icons.Default.Smartphone,
                )
            )
            BackupParts.forEach { (key, name) ->
                add(
                    SwitchRow(
                        key = key,
                        title = name,
                        detail = if (key != TV_SETTINGS_KEY) null else "Your repo links are included." + when (privateRepos) {
                            0 -> ""
                            1 -> " 1 is left out, because it may have a login."
                            else -> " $privateRepos are left out, because they may have a login."
                        },
                        on = key in keys,
                    ) { isOn ->
                        off = if (isOn) off - key else off + key
                        work.forgetLast()
                    }
                )
            }
        },
    )
}

internal val BackupPlace.icon
    get() = when (this) {
        is BackupPlace.Phone -> Icons.Default.Smartphone
        is BackupPlace.Drive -> if (drive.id.isEmpty()) Icons.Default.Tv else Icons.Default.Usb
    }
