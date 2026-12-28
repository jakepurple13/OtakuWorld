package com.programmersbox.animeworldtv.onboarding

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.extensions.InstallPagePanel
import com.programmersbox.animeworldtv.extensions.RepoLinkPanel
import com.programmersbox.animeworldtv.extensions.ReposViewModel
import com.programmersbox.animeworldtv.extensions.canStartAgain
import com.programmersbox.animeworldtv.extensions.isBuiltIn
import com.programmersbox.animeworldtv.extensions.openInstallPage
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.isExample
import com.programmersbox.animeworldtv.shell.goToExtensions
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpUntrustedApiService
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Where the titles come from. Nothing here is asked for, because a TV without extensions works too. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object SourcesStep : StepContent {
    override val title = "Plug in sources"
    override val text = "AnimeWorld has no titles of its own. Extensions connect it to sites that do, and you choose which ones to add."
    override val icon = Icons.Default.Extension
    override val shape = MaterialShapes.Clover4Leaf

    @Composable
    override fun Rows(modifier: Modifier) {
        val context = LocalContext.current
        val navActions = checkNotNull(LocalNav3Actions.current)
        val repos = koinViewModel<ReposViewModel>()
        var missingInstallPage by remember { mutableStateOf(false) }
        var addingLink by remember { mutableStateOf(false) }
        SettingsRows(
            listOf(
                OpenRow(
                    key = "allow",
                    title = "Allow installs",
                    detail = "Android wants this once, for Aniyomi extensions. CloudStream plugins work without it.",
                    icon = Icons.Default.VerifiedUser,
                    value = "Allowed".takeIf { canInstallApks() },
                ) { missingInstallPage = !context.openInstallPage() },
                OpenRow(
                    key = "repo",
                    title = "Add a repo",
                    detail = missingRepos(repos),
                    icon = Icons.Default.AddLink,
                    value = when (val count = repos.urls.collectAsState().value?.distinct()?.size) {
                        null -> null
                        0 -> "None yet"
                        1 -> "1 repo"
                        else -> "$count repos"
                    },
                ) { addingLink = true },
                extensionsRow(navActions::goToExtensions),
            ),
            modifier,
        )
        InstallPagePanel(missingInstallPage, then = "go on here", onDismiss = { missingInstallPage = false })
        RepoLinkPanel(addingLink, repos::add, onDismiss = { addingLink = false })
    }

    /** Only an extension that runs is a source. What is being installed or is on its way from the phone comes by itself. */
    @Composable
    override fun summary(): StepSummary? {
        val repository = koinInject<SourceRepository>()
        val hasLoaded by repository.hasLoaded.collectAsState()
        val sources by repository.sources.collectAsState()
        val installs by koinInject<ExtensionInstalls>().states.collectAsState()
        val setup = koinInject<ExtensionSetup>()
        val fromPhone by setup.rows.collectAsState()
        val needsPermission by setup.needsPermission.collectAsState()
        val isSkipped by setup.isSkipped.collectAsState()
        val phoneSetup by koinInject<TvOnboarding>().setup.collectAsState()
        if (!hasLoaded) return null

        val extensions = sources.filter { !it.isExample && !isBuiltIn(it.packageName) }.groupBy { it.packageName.ifBlank { it.name } }.values
        val (working, others) = extensions.partition { it.any { source -> !source.apiService.notWorking && source.apiService !is KmpUntrustedApiService } }
        val (untrusted, broken) = others.partition { it.any { source -> (source.apiService as? KmpUntrustedApiService)?.canTrust == true } }
        val (running, waiting) = fromPhone.open(needsPermission)
        val installing = installs.values.count { !it.canStartAgain } + running.size
        val isComing = phoneSetup.bringsExtensions(isSkipped)
        val text = listOfNotNull(
            "${working.size} installed".takeIf { working.isNotEmpty() },
            "installing $installing".takeIf { installing > 0 },
            "${phoneSetup?.extensions?.size} to come from your phone".takeIf { isComing },
            "${untrusted.size} ${if (untrusted.size == 1) "waits" else "wait"} for your OK".takeIf { untrusted.isNotEmpty() },
            "${waiting.size} ${if (waiting.size == 1) "waits" else "wait"} until you allow installs".takeIf { waiting.isNotEmpty() },
            "${broken.size} can't run on this TV".takeIf { broken.isNotEmpty() },
        ).joinToString().replaceFirstChar { it.uppercase() }
        return StepSummary(
            text.ifEmpty { "None yet. Without one there is nothing to watch." },
            isMissing = working.isEmpty() && installing == 0 && !isComing,
        )
    }
}

/** Android doesn't tell when it changes, but the user has to leave the app for it. */
@Composable
private fun canInstallApks(): Boolean {
    val context = LocalContext.current
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose {}
    }
    return remember(resumes) { context.packageManager.canRequestPackageInstalls() }
}

/** What to say about the links of the phone that aren't here, also not by hand. */
@Composable
private fun missingRepos(repos: ReposViewModel): String? {
    val setup by koinInject<TvOnboarding>().setup.collectAsState()
    val here = repos.urls.collectAsState().value ?: return null
    val missing = (setup?.failedRepos.orEmpty() - here.toSet()).size
    return "$missing from your phone couldn't be added".takeIf { missing > 0 }
}

@Composable
private fun extensionsRow(onClick: () -> Unit): OpenRow {
    val sources by koinInject<SourceRepository>().sources.collectAsState(emptyList())
    val installs by koinInject<ExtensionInstalls>().states.collectAsState()
    val setup = koinInject<ExtensionSetup>()
    val fromPhone by setup.rows.collectAsState()
    val needsPermission by setup.needsPermission.collectAsState()

    // One of them can have many sources
    val installed = sources.ofUser().distinctBy { it.packageName.ifBlank { it.name } }
    val packages = sources.mapTo(HashSet()) { it.packageName }
    val (running, waiting) = fromPhone.open(needsPermission)
    val installing = installs.values.count { !it.canStartAgain } + running.size
    val missing = fromPhone.count { !it.isOpen && it.packageName !in packages }
    return OpenRow(
        key = "extensions",
        title = "Pick extensions",
        detail = listOfNotNull(
            (if (installed.isEmpty()) "Installing $installing" else "Installing $installing more").takeIf { installing > 0 },
            when (waiting.size) {
                0 -> null
                1 -> "1 waits until you allow installs"
                else -> "${waiting.size} wait until you allow installs"
            },
            if (missing == 1) "1 from your phone isn't here" else "$missing from your phone aren't here".takeIf { missing > 0 },
        ).joinToString(". ").ifEmpty { null },
        icon = Icons.Default.Extension,
        value = if (installed.isEmpty()) "None yet" else installed.progress(),
        onClick = onClick,
    )
}

/** Such as "2 installed, 1 waits for your OK". */
private fun List<KmpSourceInformation>.progress(): String {
    val waiting = count { it.apiService is KmpUntrustedApiService }
    return when (waiting) {
        0 -> "$size installed"
        1 -> "$size installed, 1 waits for your OK"
        else -> "$size installed, $waiting wait for your OK"
    }
}
