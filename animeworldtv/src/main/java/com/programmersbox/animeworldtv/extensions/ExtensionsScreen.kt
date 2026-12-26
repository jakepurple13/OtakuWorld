package com.programmersbox.animeworldtv.extensions

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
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
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.cloudstream.UntrustedCloudstreamApiService
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.extensions.InstalledItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItemState
import com.programmersbox.kmpuiviews.presentation.settings.extensions.displayLang
import com.programmersbox.kmpuiviews.presentation.settings.extensions.statusText
import com.programmersbox.kmpuiviews.presentation.settings.extensions.updateRemotes
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

// Keys of the rows above the extensions. Theirs have a prefix, so they can't be one of these.
private const val ADD_LINK = "add-link"
private const val UPDATE_ALL = "update-all"

/**
 * @param addRepo checks and adds a repo link. Returns what is wrong with it, or null once it is added.
 * @param openInstallPage opens Android's "Install unknown apps" page. False if this TV has none.
 * @param closeKeyboard closes the on-screen keyboard. False if it wasn't open.
 */
class ExtensionsActions(
    val install: (KmpRemoteSources) -> Unit,
    val installAll: (List<KmpRemoteSources>) -> Unit,
    val uninstall: (KmpSourceInformation) -> Unit,
    val trust: (KmpSourceInformation) -> Unit,
    val retry: (catalog: String) -> Unit,
    val addRepo: suspend (String) -> String?,
    val canInstallApks: () -> Boolean,
    val openInstallPage: () -> Boolean,
    val closeKeyboard: () -> Boolean,
)

/** What is installed and what the catalogs offer, in one list. */
@Composable
fun ExtensionsScreen(viewModel: ExtensionListViewModel = koinViewModel()) {
    val settings = koinInject<NewSettingsHandling>()
    val context = LocalContext.current
    val view = LocalView.current
    val keyboard = LocalSoftwareKeyboardController.current
    val actions = remember(viewModel, settings, context, view, keyboard) {
        ExtensionsActions(
            install = {
                // Asked here too, because the rows follow a moment later and a second OK can come before them
                if (viewModel.catalogInstalls[it.downloadLink] != DownloadAndInstallStatus.Installing) viewModel.install(it)
            },
            // Not updateAll, which would start again what a catalog is already updating
            installAll = { remotes ->
                // As above, a second OK can come before the rows. Then at least one of these is already running.
                val running = viewModel.catalogInstalls.filterValues { it == DownloadAndInstallStatus.Installing }
                val waiting = viewModel.installedItems.updateRemotes().filter { it.downloadLink !in running }
                if (waiting.containsAll(remotes)) viewModel.installAll(remotes)
            },
            uninstall = viewModel::uninstall,
            trust = viewModel::trust,
            retry = viewModel::retry,
            addRepo = { link ->
                addRepoLink(link, settings.customUrls.first(), viewModel.customCatalogs, viewModel::addCustomUrl)
            },
            canInstallApks = context.packageManager::canRequestPackageInstalls,
            openInstallPage = context::openInstallPage,
            closeKeyboard = {
                val open = ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
                if (open) keyboard?.hide()
                open
            },
        )
    }
    val rows by remember(viewModel) {
        // Read on the main thread, where the view model changes them in more than one step. Every percent of a download
        // changes them, and a catalog can have hundreds of rows, so those are put together on another one.
        snapshotFlow { Triple(viewModel.installedItems, viewModel.catalogs, viewModel.catalogInstalls) }
            .map { (installed, catalogs, installs) ->
                withContext(Dispatchers.Default) { extensionRows(installed, catalogs, installs) }
            }
    }.collectAsState(
        // There from the first frame, so that coming back finds the same scroll position
        initial = remember(viewModel) { extensionRows(viewModel.installedItems, viewModel.catalogs, viewModel.catalogInstalls) },
    )
    ExtensionsContent(rows, actions)
}

/** Opens the page where the user allows this app to install others. False if this TV has none. */
internal fun Context.openInstallPage(): Boolean {
    val allApps = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
    val thisApp = Intent(allApps).setData("package:$packageName".toUri())
    return listOf(thisApp, allApps).any {
        try {
            startActivity(it)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}

/** A question whose first answer is no, so that pressing OK too often does nothing. */
private class Question(
    val title: String,
    val text: String,
    val yes: String,
    val icon: ImageVector,
    val onYes: () -> Unit,
)

@Composable
internal fun ExtensionsContent(rows: List<ExtensionRow>, actions: ExtensionsActions) {
    val memory = rememberTvFocusMemory()
    val listState = rememberLazyListState()
    val updates = remember(rows) { rows.filterIsInstance<ExtensionRow.Installed>().map { it.item }.updateRemotes() }
    val hasUpdateAll = updates.size > 1

    var addingLink by remember { mutableStateOf(false) }
    // As it was when it was opened, so that the choices don't change under the user's thumb
    var opened by remember { mutableStateOf<InstalledItem?>(null) }
    var question by remember { mutableStateOf<Question?>(null) }
    var missingInstallPage by remember { mutableStateOf(false) }

    fun whenAllowed(remotes: List<KmpRemoteSources>, install: () -> Unit) {
        if (remotes.none { it.isApk } || actions.canInstallApks()) {
            install()
        } else {
            // The row keeps focus, so after allowing it the user only has to press OK again
            missingInstallPage = !actions.openInstallPage()
        }
    }

    fun install(remote: KmpRemoteSources) = whenAllowed(listOf(remote)) { actions.install(remote) }

    fun choose(row: ExtensionRow) {
        when (row) {
            is ExtensionRow.Installed -> opened = row.item
            is ExtensionRow.Available -> if (row.item.canInstall) install(row.item.remote)
            is ExtensionRow.Failed -> actions.retry(row.catalog)
            is ExtensionRow.Loading, is ExtensionRow.Header -> Unit
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(top = TvSizes.SafeY)) {
            Text(
                "Extensions",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = TvSizes.ContentStart, bottom = 8.dp),
            )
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
                item(key = ADD_LINK) {
                    TvRow(
                        title = "Add a repo link",
                        detail = "Repos list more extensions to install",
                        leading = Icons.Default.Add,
                        onClick = { addingLink = true },
                        modifier = Modifier.animateItem().focusMemory(memory, ADD_LINK),
                    )
                }
                if (hasUpdateAll) {
                    item(key = UPDATE_ALL) {
                        TvRow(
                            title = "Update all",
                            detail = "${updates.size} updates",
                            leading = Icons.Default.Update,
                            onClick = { whenAllowed(updates) { actions.installAll(updates) } },
                            modifier = Modifier.animateItem().focusMemory(memory, UPDATE_ALL),
                        )
                    }
                }
                items(rows, key = { it.key }, contentType = { it is ExtensionRow.Header }) { row ->
                    if (row is ExtensionRow.Header) {
                        HeaderLine(row, Modifier.animateItem())
                    } else {
                        ExtensionLine(
                            row = row,
                            onClick = { choose(row) },
                            modifier = Modifier.animateItem().focusMemory(memory, row.key),
                        )
                    }
                }
            }
        }

        InstalledPanel(
            item = opened,
            onUpdate = ::install,
            onTrust = {
                // CloudStream trusts repos, not single extensions
                val repo = (it.apiService as? UntrustedCloudstreamApiService)?.repoUrl
                question = Question(
                    title = if (repo == null) "Trust ${it.name}?" else "Trust this repo?",
                    text = if (repo == null) {
                        "Extensions run their own code on this TV. Only trust ones whose maker you know."
                    } else {
                        "${it.apiService.displayName} comes from $repo. This trusts the whole repo: everything installed " +
                            "from it, now or later, will run its own code on this TV."
                    },
                    yes = if (repo == null) "Trust" else "Trust the repo",
                    icon = Icons.Default.VerifiedUser,
                    onYes = { actions.trust(it) },
                )
            },
            onUninstall = {
                question = Question(
                    title = "Uninstall ${it.name}?",
                    text = "Its titles can't be watched until you install it again.",
                    yes = "Uninstall",
                    icon = Icons.Default.Delete,
                    onYes = { actions.uninstall(it) },
                )
            },
            onDismiss = { opened = null },
        )
        QuestionPanel(question, onDismiss = { question = null })
        TvPanel(
            visible = missingInstallPage,
            title = "Allow installs first",
            subtitle = "This TV can't open the page for it from here. Open the TV's own Settings and look for " +
                "\"Install unknown apps\" or \"Unknown sources\", often under Apps or Security. Allow AnimeWorldTV there, " +
                "then come back and press OK on the extension again.",
            items = listOf(TvPanelItem("close", "Close", icon = Icons.Default.Close) {}),
            onDismiss = { missingInstallPage = false },
        )
        RepoLinkPanel(addingLink, actions.addRepo, actions.closeKeyboard, onDismiss = { addingLink = false })
    }

    val keys = remember(rows, hasUpdateAll) {
        buildList {
            add(ADD_LINK)
            if (hasUpdateAll) add(UPDATE_ALL)
            rows.forEach { if (it !is ExtensionRow.Header) add(it.key) }
        }
    }
    val fallback = remember { FocusFallback() }
    RestoreFocus(
        memory = memory,
        keys = keys,
        first = fallback.update(
            newKeys = keys,
            // Unobserved, or every focus move would run this screen again
            last = Snapshot.withoutReadObservation { memory.lastKey },
            start = rows.firstOrNull { it is ExtensionRow.Installed || it is ExtensionRow.Available }?.key ?: ADD_LINK,
        ),
    )

    // An update or an install moves a row to another place in the list, and focus goes with it
    LaunchedEffect(rows) {
        // The new rows are laid out by the next frame
        withFrameNanos { }
        val key = memory.lastKey
        val index = rows.indexOfFirst { it.key == key }
        if (index < 0 || listState.layoutInfo.visibleItemsInfo.any { it.key == key }) return@LaunchedEffect
        listState.scrollToItem(index + if (hasUpdateAll) 2 else 1)
    }
}

/** Decides which row gets focus when the one that had it is gone, or when none had it yet. */
private class FocusFallback {
    private var keys = emptyList<String>()
    private var key = ADD_LINK

    /**
     * @param last the row that has focus or had it last
     * @param start the row to begin with. It is only followed until there is an extension, because focus that moves by
     * itself makes the user press OK on something else.
     */
    fun update(newKeys: List<String>, last: String?, start: String): String {
        if (newKeys === keys) return key
        val left = newKeys.toSet()
        val goneFrom = if (last in left) -1 else keys.indexOf(last)
        if (goneFrom >= 0) {
            // What took its place: the row after the nearest one above it that is still there
            val above = (goneFrom - 1 downTo 0).firstOrNull { keys[it] in left }?.let { newKeys.indexOf(keys[it]) } ?: -1
            key = newKeys[(above + 1).coerceAtMost(newKeys.lastIndex)]
        } else if (key == ADD_LINK || key !in left) {
            key = start
        }
        keys = newKeys
        return key
    }
}

@Composable
private fun HeaderLine(row: ExtensionRow.Header, modifier: Modifier) {
    Column(modifier.padding(top = 14.dp, bottom = 4.dp)) {
        Text(row.title, style = MaterialTheme.typography.titleMedium)
        if (row.note != null) {
            Text(
                row.note,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ExtensionLine(row: ExtensionRow, onClick: () -> Unit, modifier: Modifier) {
    val (title, detail, icon) = when (row) {
        is ExtensionRow.Header -> return
        is ExtensionRow.Installed -> Triple(
            row.item.info.name,
            row.item.detail(),
            when {
                row.item.untrusted != null -> Icons.Default.Warning
                row.item.update != null -> Icons.Default.Update
                else -> Icons.Default.Extension
            },
        )

        is ExtensionRow.Available -> Triple(row.item.remote.name, row.item.detail(), Icons.Default.Download)
        is ExtensionRow.Loading -> Triple("Loading ${row.catalog}…", null, Icons.Default.HourglassEmpty)
        is ExtensionRow.Failed -> Triple(
            "Couldn't load ${row.catalog}",
            listOfNotNull(row.message, "Press OK to try again").joinToString(" · "),
            Icons.Default.CloudOff,
        )
    }
    TvRow(title = title, detail = detail, leading = icon, onClick = onClick, modifier = modifier)
}

/** What OK on an installed extension offers. Open while [item] isn't null. */
@Composable
private fun InstalledPanel(
    item: InstalledItem?,
    onUpdate: (KmpRemoteSources) -> Unit,
    onTrust: (KmpSourceInformation) -> Unit,
    onUninstall: (KmpSourceInformation) -> Unit,
    onDismiss: () -> Unit,
) {
    val untrusted = item?.untrusted
    TvPanel(
        visible = item != null,
        title = item?.info?.name.orEmpty(),
        subtitle = if (untrusted?.canTrust == true) {
            "This extension is untrusted (${untrusted.reason}). It doesn't run until you trust it."
        } else {
            item?.detail()
        },
        items = buildList {
            if (item == null) return@buildList
            val update = item.update?.takeIf { it.downloadLink.isNotBlank() && item.installing.canStartAgain }
            if (update != null) {
                add(TvPanelItem("update", "Update to ${update.version}", icon = Icons.Default.Update) { onUpdate(update) })
            }
            if (untrusted?.canTrust == true) {
                add(TvPanelItem("trust", "Trust", icon = Icons.Default.VerifiedUser) { onTrust(item.info) })
            }
            add(TvPanelItem("uninstall", "Uninstall", icon = Icons.Default.Delete) { onUninstall(item.info) })
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun QuestionPanel(question: Question?, onDismiss: () -> Unit) {
    TvPanel(
        visible = question != null,
        title = question?.title.orEmpty(),
        subtitle = question?.text,
        items = if (question == null) emptyList() else listOf(
            TvPanelItem("no", "Cancel", icon = Icons.Default.Close) {},
            TvPanelItem("yes", question.yes, icon = question.icon, onClick = question.onYes),
        ),
        onDismiss = onDismiss,
    )
}

/** CloudStream plugins are files that the app loads itself. Everything else goes to Android's installer. */
private val KmpRemoteSources.isApk
    get() = !downloadLink.substringBefore('?').substringBefore('#').endsWith(".cs3", ignoreCase = true)

/** Whether nothing is being installed, or only something that has stopped. */
private val DownloadAndInstallStatus?.canStartAgain
    get() = this == null || this is DownloadAndInstallStatus.Error || this == DownloadAndInstallStatus.PermissionRequired

private val RemoteItem.canInstall
    get() = remote.downloadLink.isNotBlank() && (state as? RemoteItemState.Installing)?.status.canStartAgain

private fun RemoteItem.detail(): String {
    val status = (state as? RemoteItemState.Installing)?.status
    return when {
        remote.downloadLink.isBlank() -> "No download link"
        status == null -> listOfNotNull(
            remote.lang.takeIf { it.isNotBlank() }?.let(::displayLang),
            "Version ${remote.version}",
            "18+".takeIf { remote.nsfw },
        ).joinToString(" · ")

        status.canStartAgain -> "${statusText(status)} · Press OK to try again"
        else -> statusText(status)
    }
}

private fun InstalledItem.detail(): String? {
    val trust = untrusted?.let {
        if (it.canTrust) "Untrusted, so it doesn't run. Press OK to decide" else "Can't be used: ${it.reason}"
    }
    val newVersion = update?.version
    val state = when {
        installing != null -> statusText(installing!!)
        newVersion != null -> listOf(version, newVersion).filter { it.isNotBlank() }.joinToString(" → ", prefix = "Update: ")
        version.isNotBlank() -> "Version $version"
        else -> null
    }
    return listOfNotNull(trust, state).joinToString(" · ").ifEmpty { null }
}
