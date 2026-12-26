package com.programmersbox.animeworldtv.extensions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvPanelFrame
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CustomRepoChecker
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CustomRepoStatus
import com.programmersbox.kmpuiviews.presentation.settings.extensions.savedRepoMatching
import com.programmersbox.kmpuiviews.presentation.settings.extensions.shortMessage
import com.programmersbox.kmpuiviews.presentation.settings.extensions.unsupportedText
import kotlinx.coroutines.coroutineScope

private class LinkDraft {
    var text by mutableStateOf("")
    var error by mutableStateOf<String?>(null)

    /** The link that is being checked. */
    var submitted by mutableStateOf<String?>(null)
}

/**
 * Asks for the link of a repo.
 *
 * @param addRepo checks and adds a link. Returns what is wrong with it, or null once it is added.
 * @param closeKeyboard closes the on-screen keyboard. False if it wasn't open.
 */
@Composable
internal fun RepoLinkPanel(
    visible: Boolean,
    addRepo: suspend (String) -> String?,
    closeKeyboard: () -> Boolean,
    onDismiss: () -> Unit,
) {
    val draft = remember(visible) { LinkDraft() }

    // Out here, because the frame keeps its old content while it slides away, and closing has to stop the check
    LaunchedEffect(draft, draft.submitted) {
        val link = draft.submitted ?: return@LaunchedEffect
        val error = addRepo(link)
        draft.error = error
        draft.submitted = null
        if (error == null) onDismiss()
    }

    fun submit() {
        if (draft.submitted != null) return
        // It would cover the error
        closeKeyboard()
        draft.error = null
        draft.submitted = draft.text.trim()
    }

    TvPanelFrame(
        visible = visible,
        title = "Add a repo link",
        // Aniyomi extensions signed with their repo's key run without a trust question
        subtitle = "A repo is a list of extensions on the web. Its page shows the link to use here. " +
            "Adding a repo also trusts the extensions it signs, so they run without asking you first.",
        onDismiss = onDismiss,
    ) {
        LinkField(
            text = draft.text,
            onChange = {
                draft.text = it
                draft.error = null
                draft.submitted = null
            },
            onDone = ::submit,
        )
        draft.error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        TvButton(
            text = if (draft.submitted == null) "Add" else "Checking…",
            icon = Icons.Default.Add,
            primary = true,
            onClick = ::submit,
        )
    }

    // After the frame, so that it comes before the frame's own. Most keyboards take Back themselves, but not all.
    BackHandler(enabled = visible) { if (!closeKeyboard()) onDismiss() }
}

/** One line of text in the look of the other controls. */
@Composable
private fun LinkField(text: String, onChange: (String) -> Unit, onDone: () -> Unit) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val contentColor = if (focused) colors.inverseOnSurface else colors.onSurface
    BasicTextField(
        value = text,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = contentColor),
        cursorBrush = SolidColor(contentColor),
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        interactionSource = interactions,
        decorationBox = { field ->
            Box {
                if (text.isEmpty()) {
                    Text(
                        "https://…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor.copy(alpha = .6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                field()
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            // A text field keeps the arrows for its cursor
            .onPreviewKeyEvent {
                val action: () -> Unit = when (it.key) {
                    Key.DirectionDown -> { { focusManager.moveFocus(FocusDirection.Down) } }
                    // Back closed the keyboard, and focus never left the field
                    Key.DirectionCenter -> { { keyboard?.show() } }
                    else -> return@onPreviewKeyEvent false
                }
                if (it.type == KeyEventType.KeyDown) action()
                true
            }
            .background(if (focused) colors.inverseSurface else Color.White.copy(alpha = .07f), RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    )
}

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
