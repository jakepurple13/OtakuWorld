package com.programmersbox.animeworldtv.data

import android.text.format.DateUtils
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Restore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.programmersbox.animeworldtv.account.AccountPage
import com.programmersbox.animeworldtv.downloads.sizeText
import com.programmersbox.animeworldtv.extensions.Question
import com.programmersbox.animeworldtv.extensions.QuestionPanel
import com.programmersbox.animeworldtv.settings.InfoRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SettingsRow
import com.programmersbox.animeworldtv.settings.SwitchRow
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.animeworldtv.setup.BackupContents
import com.programmersbox.animeworldtv.setup.SetupRestore
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

/**
 * The backups on the drives.
 *
 * @param isSetup whether it is open during the setup, where the user has just chosen settings
 */
@Serializable
data class RestoreKey(val isSetup: Boolean = false) : NavKey

/** What is in one of them. */
@Serializable
data class RestoreContentsKey(val path: String, val isSetup: Boolean = false) : NavKey

@Composable
fun RestoreScreen(places: BackupPlaces = koinInject(), isSetup: Boolean = false) {
    val context = LocalContext.current
    val navActions = LocalNavActions.current
    val backups by remember(places) { places.observeBackups() }.collectAsStateWithLifecycle(null)
    AccountPage(
        title = "Restore",
        text = "Backups on this TV and on its USB drives",
        rows = backups?.map { backup ->
            OpenRow(
                key = backup.file!!.path,
                title = backup.name,
                detail = "${backup.place.name} · ${sizeText(backup.sizeBytes)}",
                icon = backup.place.icon,
                value = DateUtils.formatDateTime(context, backup.savedAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME),
            ) { navActions.navigate(RestoreContentsKey(backup.file.path, isSetup)) }
        }?.ifEmpty {
            listOf(
                InfoRow(
                    key = "none",
                    title = "No backups found",
                    detail = "To use one from the phone app, copy it on a computer to Android/data/${context.packageName}/files/Backups on a USB drive",
                    icon = Icons.Default.Info,
                )
            )
        }.orEmpty(),
    )
}

/** @param backup null if it is gone */
private class OpenBackup(val backup: SavedBackup?, val contents: BackupContents?)

@Composable
fun RestoreContentsScreen(
    path: String,
    places: BackupPlaces = koinInject(),
    restore: SetupRestore = koinInject(),
    work: BackupWork = koinInject(),
    isSetup: Boolean = false,
) {
    // Read again when a drive comes or goes
    val open by remember(path) {
        places.observeBackups().map { backups ->
            val backup = backups.find { it.file?.path == path }
            OpenBackup(backup, backup?.file?.let { restore.contents(it) })
        }
    }.collectAsStateWithLifecycle(null)
    val state by work.state.collectAsStateWithLifecycle()
    var off by rememberSaveable { mutableStateOf(if (isSetup) listOf(TV_SETTINGS_KEY) else emptyList()) }
    var question by remember { mutableStateOf<Question?>(null) }
    var isStillThere by remember { mutableStateOf(false) }
    val navActions = LocalNavActions.current
    val save = rememberSave(failed = "Couldn't delete that")

    AccountPage(
        title = "Restore",
        text = open?.backup?.name.orEmpty(),
        rows = when (val contents = open?.contents) {
            null -> listOf(
                if (open == null) InfoRow("reading", "Looking into the backup…")
                else InfoRow("gone", "This backup isn't there any more", icon = Icons.Default.ErrorOutline)
            )

            else -> contents.rows(
                off = off,
                isSetup = isSetup,
                restoreRow = { keys ->
                    val task = BackupTask.Restore(path)
                    OpenRow(
                        key = "restore",
                        title = "Restore",
                        detail = state.messageFor(task)
                            ?: if (keys.isEmpty()) "Turn on what to restore first" else "Adds what isn't on this TV",
                        icon = Icons.Default.Restore,
                        value = state.restoringText.takeIf { state.running == task },
                        busy = state.running != null,
                        announces = true,
                    ) {
                        if (keys.isNotEmpty()) question = Question(
                            title = "Restore this backup?",
                            text = "What you deleted since then comes back. What is newer on this TV stays as it is.",
                            yes = "Restore",
                            icon = Icons.Default.Restore,
                            onYes = { work.restore(path, keys) },
                        )
                    }
                },
                onChange = { key, isOn ->
                    off = if (isOn) off - key else off + key
                    work.forgetLast()
                },
            ).toMutableList().apply {
                add(
                    1,
                    OpenRow(
                        key = "delete",
                        title = "Delete this backup",
                        detail = if (isStillThere) "Couldn't delete it" else null,
                        icon = Icons.Default.Delete,
                        busy = state.running != null,
                        announces = true,
                    ) {
                        question = Question(
                            title = "Delete “${open?.backup?.name}”?",
                            text = "What is on this TV stays as it is.",
                            yes = "Delete",
                            icon = Icons.Default.Delete,
                            onYes = {
                                save {
                                    isStillThere = !places.delete(path)
                                    if (!isStillThere) navActions.popBackStack(RestoreContentsKey(path, isSetup), inclusive = true)
                                }
                            },
                        )
                    },
                )
            }
        },
    ) {
        QuestionPanel(question, onDismiss = { question = null })
    }
}

private fun BackupContents.rows(
    off: List<String>,
    isSetup: Boolean,
    restoreRow: (keys: Set<String>) -> OpenRow,
    onChange: (key: String, isOn: Boolean) -> Unit,
): List<SettingsRow> = buildList {
    val readable = counts.filterValues { it != null }.keys
    if (readable.isNotEmpty()) add(restoreRow(readable - off.toSet()))
    BackupParts.filterKeys { it in counts }.forEach { (key, name) ->
        val count = counts[key]
        add(
            when {
                count == null -> InfoRow(key, name, "Can't be read", Icons.Default.ErrorOutline)
                // Never the names of lists: they can be locked
                else -> SwitchRow(
                    key = key,
                    title = name,
                    detail = when {
                        key == TV_SETTINGS_KEY -> "Replaces those on this TV, but not its look, its drive and its accounts" +
                            // They are off there, and the user may miss the repos
                            if (isSetup) ". Also adds the repo links of the backup" else ""
                        count == 1 -> "1 entry"
                        else -> "$count entries"
                    },
                    on = key !in off,
                ) { onChange(key, it) }
            }
        )
    }
    if (isCutShort) add(InfoRow("rest", "The rest of this backup can't be read", icon = Icons.Default.ErrorOutline))
    if (counts.isEmpty()) {
        add(InfoRow("none", if (hasOthers) "Nothing in it is for a TV" else "This file isn't a backup", icon = Icons.Default.ErrorOutline))
    } else if (hasOthers) {
        add(InfoRow("others", "There is more in it that the app can't restore on a TV", "Such as the settings of a phone", Icons.Default.Info))
    }
}
