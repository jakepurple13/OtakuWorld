package com.programmersbox.animeworldtv.extensions

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.input.KeyboardType
import com.programmersbox.animeworldtv.ui.TvTextPanel
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CustomRepoChecker
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CustomRepoStatus
import com.programmersbox.kmpuiviews.presentation.settings.extensions.savedRepoMatching
import com.programmersbox.kmpuiviews.presentation.settings.extensions.shortMessage
import com.programmersbox.kmpuiviews.presentation.settings.extensions.unsupportedText
import kotlinx.coroutines.coroutineScope

/**
 * Asks for the link of a repo.
 *
 * @param addRepo checks and adds a link. Returns what is wrong with it, or null once it is added.
 */
@Composable
internal fun RepoLinkPanel(visible: Boolean, addRepo: suspend (String) -> String?, onDismiss: () -> Unit) = TvTextPanel(
    visible = visible,
    title = "Add a repo link",
    // Aniyomi extensions signed with their repo's key run without a trust question
    subtitle = "A repo is a list of extensions on the web. Its page shows the link to use here. " +
        "Adding a repo also trusts the extensions it signs, so they run without asking you first.",
    initial = "",
    button = "Add",
    singleLine = true,
    keyboard = KeyboardType.Uri,
    onDone = addRepo,
    onDismiss = onDismiss,
    placeholder = "https://…",
    icon = Icons.Default.Add,
    busyButton = "Checking…",
)

/**
 * Adds [link] if one of [catalogs] can read it.
 *
 * The phone saves a link first and shows what is wrong with it in its list of repos. The TV has no such list, so a link
 * that doesn't work is not saved.
 *
 * @return what is wrong with the link, or null once it is added
 */
internal suspend fun addRepoLink(
    link: String,
    saved: List<String>,
    catalogs: List<KmpExternalCustomApiServicesCatalog>,
    add: (String) -> Unit,
): String? {
    if (link.isBlank()) return "Type the link first."
    if (savedRepoMatching(link, saved) != null) return "You already added this repo."
    // The scope ends when the check does
    val checker = coroutineScope { CustomRepoChecker({ catalogs }, this).also { it.sync(listOf(link)) } }
    return when (val status = checker.statuses[link]) {
        is CustomRepoStatus.Failed -> "${shortMessage(status.message)}. Check the link or try again later."
        is CustomRepoStatus.Unsupported -> unsupportedText(catalogs.map { it.name })
        is CustomRepoStatus.Found -> {
            add(link)
            null
        }

        CustomRepoStatus.Checking, null -> error("The check has ended")
    }
}
