package com.programmersbox.kmpuiviews.presentation.releasenotes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.ChangelogPlatform
import com.programmersbox.kmpuiviews.releasenotes.ChangelogText
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.release_notes_android
import otakuworld.kmpuiviews.generated.resources.release_notes_desktop
import otakuworld.kmpuiviews.generated.resources.release_notes_fixed
import otakuworld.kmpuiviews.generated.resources.release_notes_improved
import otakuworld.kmpuiviews.generated.resources.release_notes_new
import otakuworld.kmpuiviews.generated.resources.release_notes_pick_pr
import otakuworld.kmpuiviews.generated.resources.release_notes_pr
import otakuworld.kmpuiviews.generated.resources.release_notes_removed
import otakuworld.kmpuiviews.generated.resources.release_notes_under_the_hood

const val CHANGELOG_ROW_TAG = "changelog_row"

fun prUrl(number: Int): String = "https://github.com/jakepurple13/OtakuWorld/pull/$number"

private val markup = Regex("""\*\*(.+?)\*\*|`([^`]+)`""")

/** Draws `**bold**` and `` `code` `` with the markers removed; anything unmatched stays as typed. */
fun changelogAnnotatedString(text: String, codeStyle: SpanStyle): AnnotatedString = buildAnnotatedString {
    var last = 0
    markup.findAll(text).forEach { match ->
        append(text.substring(last, match.range.first))
        val bold = match.groups[1]
        if (bold != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold.value) }
        } else {
            withStyle(codeStyle) { append(match.groups[2]!!.value) }
        }
        last = match.range.last + 1
    }
    append(text.substring(last))
}

/** Label for a counted kind; null for [ChangeKind.Other], which never gets a tag. */
fun ChangeKind.labelRes(): StringResource? = when (this) {
    ChangeKind.New -> Res.string.release_notes_new
    ChangeKind.Improved -> Res.string.release_notes_improved
    ChangeKind.Fixed -> Res.string.release_notes_fixed
    ChangeKind.UnderTheHood -> Res.string.release_notes_under_the_hood
    ChangeKind.Removed -> Res.string.release_notes_removed
    ChangeKind.Other -> null
}

/** Tag background and text colour for [kind]. */
@Composable
fun kindColors(kind: ChangeKind): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    return when (kind) {
        ChangeKind.New -> c.primaryContainer to c.onPrimaryContainer
        ChangeKind.Improved -> c.tertiaryContainer to c.onTertiaryContainer
        ChangeKind.Fixed -> c.errorContainer to c.onErrorContainer
        ChangeKind.UnderTheHood -> c.surfaceContainerHighest to c.onSurfaceVariant
        ChangeKind.Removed -> c.secondaryContainer to c.onSecondaryContainer
        ChangeKind.Other -> c.surfaceContainerHighest to c.onSurfaceVariant
    }
}

/** Colour of [kind]'s segment in the kind-mix bar. */
@Composable
fun kindBarColor(kind: ChangeKind): Color {
    val c = MaterialTheme.colorScheme
    return when (kind) {
        ChangeKind.New -> c.primary
        ChangeKind.Improved -> c.tertiary
        ChangeKind.Fixed -> c.error
        ChangeKind.Removed -> c.secondary
        ChangeKind.UnderTheHood, ChangeKind.Other -> c.outline
    }
}

@Composable
fun ChangeTag(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = content,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(container)
            .padding(horizontal = 7.dp, vertical = 1.dp)
    )
}

/**
 * One changelog line. [kind] null (Highlights) draws no tags. One PR opens it, several open a
 * picker sheet, none leaves the row inert.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChangelogRow(
    text: ChangelogText,
    kind: ChangeKind?,
    platform: ChangelogPlatform,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val codeStyle = SpanStyle(
        fontFamily = FontFamily.Monospace,
        background = LocalContentColor.current.copy(alpha = 0.12f),
    )
    val prs = text.prs
    val click: Modifier = when (prs.size) {
        0 -> Modifier
        1 -> Modifier.clickable(
            onClickLabel = stringResource(Res.string.release_notes_pr, prs.single()),
            role = Role.Button,
        ) { uriHandler.openUri(prUrl(prs.single())) }

        else -> Modifier.clickable(
            onClickLabel = stringResource(Res.string.release_notes_pick_pr, prs.size),
            role = Role.Button,
        ) { showPicker = true }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .testTag(CHANGELOG_ROW_TAG)
            .then(click)
            .padding(horizontal = 6.dp, vertical = 10.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f)
        ) {
            val kindLabel = kind?.labelRes()
            val platformLabel = when (platform) {
                ChangelogPlatform.All -> null
                ChangelogPlatform.Android -> Res.string.release_notes_android
                ChangelogPlatform.Desktop -> Res.string.release_notes_desktop
            }
            if (kind != null && (kindLabel != null || platformLabel != null)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (kindLabel != null) {
                        val (container, content) = kindColors(kind)
                        ChangeTag(stringResource(kindLabel), container, content)
                    }
                    if (platformLabel != null) {
                        ChangeTag(
                            stringResource(platformLabel),
                            MaterialTheme.colorScheme.surfaceContainerHighest,
                            MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Text(
                changelogAnnotatedString(text.text, codeStyle),
                style = MaterialTheme.typography.bodyMedium,
            )
            text.nested.forEach { line ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Text("•", style = MaterialTheme.typography.bodySmall)
                    Text(
                        changelogAnnotatedString(line, codeStyle),
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalContentColor.current.copy(alpha = 0.75f),
                    )
                }
            }
            if (prs.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    prs.forEach { number ->
                        val primary = MaterialTheme.colorScheme.primary
                        ChangeTag(
                            text = "#$number",
                            container = primary.copy(alpha = 0.1f),
                            content = if (kind == null) LocalContentColor.current else primary,
                        )
                    }
                }
            }
        }
        when (prs.size) {
            0 -> Unit
            1 -> Icon(
                Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                modifier = Modifier
                    .size(20.dp)
                    .align(Alignment.CenterVertically)
            )

            else -> Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                modifier = Modifier
                    .size(20.dp)
                    .align(Alignment.CenterVertically)
            )
        }
    }

    if (showPicker) {
        PrPickerSheet(prs = prs, onDismiss = { showPicker = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrPickerSheet(prs: List<Int>, onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Text(
            stringResource(Res.string.release_notes_pick_pr, prs.size),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
        )
        prs.forEach { number ->
            ListItem(
                headlineContent = { Text(stringResource(Res.string.release_notes_pr, number)) },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable {
                    uriHandler.openUri(prUrl(number))
                    scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
                }
            )
        }
    }
}
