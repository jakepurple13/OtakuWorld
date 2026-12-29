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
import com.programmersbox.animeworldtv.extensions.InstallPagePanel
import com.programmersbox.animeworldtv.extensions.RepoLinkPanel
import com.programmersbox.animeworldtv.extensions.ReposViewModel
import com.programmersbox.animeworldtv.extensions.openInstallPage
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.shell.goToExtensions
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
        val hasLoaded by koinInject<SourceRepository>().hasLoaded.collectAsState()
        val counts = rememberExtensionCounts()
        if (!hasLoaded) return null

        val text = listOfNotNull(
            counts.workingText,
            "installing ${counts.installing}".takeIf { counts.installing > 0 },
            "${counts.coming} to come from your phone".takeIf { counts.coming > 0 },
            counts.untrustedText,
            counts.waitingText,
            counts.brokenText,
        ).joinToString().replaceFirstChar { it.uppercase() }
        return StepSummary(text.ifEmpty { "None yet. Without one there is nothing to watch." }, isMissing = !counts.isEnough)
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
    val counts = rememberExtensionCounts()
    val has = listOfNotNull(counts.workingText, counts.untrustedText, counts.brokenText).joinToString()
    return OpenRow(
        key = "extensions",
        title = "Pick extensions",
        detail = listOfNotNull(
            (if (counts.working == 0) "Installing ${counts.installing}" else "Installing ${counts.installing} more").takeIf { counts.installing > 0 },
            counts.waitingText,
            (if (counts.missing == 1) "1 from your phone isn't here" else "${counts.missing} from your phone aren't here").takeIf { counts.missing > 0 },
        ).joinToString(". ").ifEmpty { null },
        icon = Icons.Default.Extension,
        value = has.ifEmpty { "None yet" },
        onClick = onClick,
    )
}
