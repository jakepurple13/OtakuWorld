package com.programmersbox.animeworldtv.extensions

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
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.settings.readAgain
import com.programmersbox.animeworldtv.ui.FocusFallback
import com.programmersbox.animeworldtv.ui.KeepFocusInView
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CustomRepoChecker
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CustomRepoStatus
import com.programmersbox.kmpuiviews.presentation.settings.extensions.shortMessage
import com.programmersbox.kmpuiviews.presentation.settings.extensions.unsupportedText
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** The page with the links to lists of extensions. */
@Serializable
data object ReposKey : NavKey

/** A repo's key has a prefix, so it can't be this one. */
private const val ADD_LINK = "add-link"

data class Repo(val url: String, val status: CustomRepoStatus) {
    val key get() = "repo:$url"

    /** Without what comes after the path, which can be a key. */
    val link get() = url.trim().substringAfter("://").substringBefore('?').substringBefore('#')
    val name get() = (status as? CustomRepoStatus.Found)?.repoName ?: link
}

/** @param add checks and adds a link. Returns what is wrong with it, or null once it is added. */
class ReposActions(
    val add: suspend (String) -> String?,
    val remove: (url: String) -> Unit,
    val recheck: (url: String) -> Unit,
)

/** Only asks the repos themselves. The view model of the Extensions page would load every catalog again. */
class ReposViewModel(
    private val settings: NewSettingsHandling,
    private val customCatalogs: () -> List<KmpExternalCustomApiServicesCatalog>,
) : ViewModel() {
    private val checker = CustomRepoChecker(customCatalogs, viewModelScope)

    val catalogNames get() = customCatalogs().map { it.name }

    /** Null until they are read. */
    val urls: StateFlow<List<String>?> = settings.customUrls
        .readAgain()
        .onEach(checker::sync)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun status(url: String) = checker.statuses[url] ?: CustomRepoStatus.Checking

    suspend fun add(link: String) = addRepoLink(link, settings.customUrls.first(), customCatalogs()) {
        // The user can leave the page right after the check
        withContext(NonCancellable) { settings.addCustomUrl(it) }
    }

    fun remove(url: String) {
        viewModelScope.launch { settings.removeCustomUrl(url) }
    }

    fun recheck(url: String) = checker.recheck(url)
}

@Composable
fun ReposScreen(viewModel: ReposViewModel = koinViewModel()) {
    val urls by viewModel.urls.collectAsState()
    val sources by koinInject<SourceRepository>().sources.collectAsState()
    ReposContent(
        // The same link twice is one repo
        repos = urls?.distinct()?.map { Repo(it, viewModel.status(it)) },
        installed = remember(sources) { sources.mapTo(HashSet()) { it.packageName } },
        catalogNames = viewModel.catalogNames,
        actions = remember(viewModel) { ReposActions(viewModel::add, viewModel::remove, viewModel::recheck) },
    )
}

/** @param repos null until they are known */
@Composable
internal fun ReposContent(repos: List<Repo>?, installed: Set<String>, catalogNames: List<String>, actions: ReposActions) {
    val memory = rememberTvFocusMemory()
    val listState = rememberLazyListState()
    var addingLink by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf<Repo?>(null) }
    var question by remember { mutableStateOf<Question?>(null) }
    val keys = repos?.map { it.key }.let { urls -> remember(urls) { urls?.plus(ADD_LINK).orEmpty() } }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(top = TvSizes.SafeY)) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(start = TvSizes.ContentStart, end = TvSizes.SafeX, bottom = 8.dp),
            ) {
                Text("Repos", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Lists of extensions on the web. What they have is in Catalog and CloudStream.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (repos != null) {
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
                    items(repos, key = { it.key }) { repo ->
                        TvRow(
                            title = repo.name,
                            detail = repo.detail(installed, catalogNames),
                            leading = when (repo.status) {
                                CustomRepoStatus.Checking -> Icons.Default.HourglassEmpty
                                is CustomRepoStatus.Found -> Icons.Default.Link
                                is CustomRepoStatus.Failed, is CustomRepoStatus.Unsupported -> Icons.Default.CloudOff
                            },
                            onClick = { opened = repo },
                            modifier = Modifier.animateItem().focusMemory(memory, repo.key),
                        )
                    }
                    item(key = ADD_LINK) {
                        TvRow(
                            title = "Add a repo link",
                            detail = "Repos list more extensions to install",
                            leading = Icons.Default.Add,
                            onClick = { addingLink = true },
                            modifier = Modifier.animateItem().focusMemory(memory, ADD_LINK),
                        )
                    }
                }
            }
        }

        TvPanel(
            visible = opened != null,
            title = opened?.name.orEmpty(),
            subtitle = opened?.link,
            items = opened?.let { repo ->
                listOf(
                    TvPanelItem("check", "Check again", icon = Icons.Default.Refresh) { actions.recheck(repo.url) },
                    TvPanelItem("remove", "Remove this repo", icon = Icons.Default.Delete) {
                        question = Question(
                            title = "Remove this repo?",
                            text = "What you installed from it stays, but gets no more updates.",
                            yes = "Remove",
                            icon = Icons.Default.Delete,
                            onYes = { actions.remove(repo.url) },
                        )
                    },
                )
            }.orEmpty(),
            onDismiss = { opened = null },
        )
        QuestionPanel(question, onDismiss = { question = null })
        RepoLinkPanel(addingLink, actions.add, onDismiss = { addingLink = false })
    }

    val fallback = remember { FocusFallback(whileEmpty = ADD_LINK) }
    RestoreFocus(
        memory = memory,
        keys = keys,
        first = fallback.update(
            newKeys = keys,
            // Unobserved, or every focus move would run this page again
            last = Snapshot.withoutReadObservation { memory.lastKey },
            start = keys.firstOrNull() ?: ADD_LINK,
        ),
    )
}

private fun Repo.detail(installed: Set<String>, catalogNames: List<String>): String = when (status) {
    CustomRepoStatus.Checking -> "Checking…"
    is CustomRepoStatus.Found -> {
        val remotes = status.remotes
        val packages = remotes.map { it.packageName }
        val count = if (remotes.size == 1) "1 extension" else "${remotes.size} extensions"
        "${status.catalogName} · $count, ${packages.count { it.isNotBlank() && it in installed }} installed"
    }

    is CustomRepoStatus.Failed -> "Couldn't be loaded: ${shortMessage(status.message.replace(url.trim(), link))}"
    is CustomRepoStatus.Unsupported -> unsupportedText(catalogNames)
}
