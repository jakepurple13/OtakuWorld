package com.programmersbox.kmpuiviews.presentation.components.translate

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.kmpuiviews.translation.AUTO_DETECT
import com.programmersbox.kmpuiviews.translation.languageName

const val TRANSLATE_FROM_TAG = "translateFrom"
const val TRANSLATE_TO_TAG = "translateTo"
const val TRANSLATE_SWAP_TAG = "translateSwap"
const val TRANSLATE_SEARCH_TAG = "translateSearch"
const val FROM_OPTION_TAG = "fromOption:"
const val TO_OPTION_TAG = "toOption:"
const val AUTO_DETECT_KEY = AUTO_DETECT
const val FROM_LIST_TAG = "fromList"

/** From ⇄ To: [from] and [to] are the names shown. Tapping one calls [onFrom] or [onTo]. */
@Composable
fun LanguagePairRow(
    from: String,
    to: String,
    swapEnabled: Boolean,
    onFrom: () -> Unit,
    onSwap: () -> Unit,
    onTo: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        LanguageButton(
            label = "From",
            value = from,
            tag = TRANSLATE_FROM_TAG,
            onClick = onFrom,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onSwap,
            enabled = swapEnabled,
            modifier = Modifier
                .testTag(TRANSLATE_SWAP_TAG)
                .semantics { contentDescription = "Swap languages" },
        ) { Icon(Icons.Default.SwapHoriz, contentDescription = null) }
        LanguageButton(
            label = "To",
            value = to,
            tag = TRANSLATE_TO_TAG,
            onClick = onTo,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun LanguageButton(label: String, value: String, tag: String, onClick: () -> Unit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag(tag)) {
            Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
    }
}

/** A language in the From list, with an optional line under its name. */
data class LanguageRow(val code: String, val sub: String? = null)

/** [title] null = no header. */
data class LanguageSection(val title: String?, val rows: List<LanguageRow>)

/**
 * Auto-detect first ([selected] null), then each section with rows under its title, then [footer].
 * [footer] puts the modifier it is given on its root. Without [enabled] no row can be picked.
 * [headerColor] is the surface behind the list, so the sticky headers hide the rows passing under them.
 * A code appears in one section only: rows are keyed by it.
 */
@Composable
fun FromLanguageList(
    selected: String?,
    enabled: Boolean,
    sections: List<LanguageSection>,
    onPick: (String?) -> Unit,
    autoLabel: String = "Auto-detect",
    headerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    footer: (@Composable (Modifier) -> Unit)? = null,
) {
    Column {
        if (!enabled) {
            Text(
                "Set a target first",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        LazyColumn(Modifier.heightIn(max = 240.dp).testTag(FROM_LIST_TAG)) {
            item(key = AUTO_DETECT_KEY) {
                OptionRow(
                    text = autoLabel,
                    selected = selected == null,
                    tag = FROM_OPTION_TAG + AUTO_DETECT_KEY,
                    onClick = { onPick(null) },
                    enabled = enabled,
                    modifier = Modifier.animateItem(),
                )
            }
            for ((title, rows) in sections) {
                if (rows.isEmpty()) continue
                if (title != null) {
                    stickyHeader(key = "header:$title") {
                        Text(
                            title,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .animateItem()
                                .fillMaxWidth()
                                .background(headerColor)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
                items(rows, key = { it.code }) { row ->
                    OptionRow(
                        text = languageName(row.code),
                        sub = row.sub,
                        selected = selected == row.code,
                        tag = FROM_OPTION_TAG + row.code,
                        onClick = { onPick(row.code) },
                        enabled = enabled,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (footer != null) {
                item(key = "footer") { footer(Modifier.animateItem()) }
            }
        }
    }
}

/**
 * Search, recent targets, then every language the translator supports; "pack needed" where it must
 * download one. [recentTargets] and [packsNeeded] must be stable references: a new instance loads
 * the lists again.
 */
@Composable
fun ToLanguageList(
    selected: String?,
    recentTargets: suspend () -> List<String>,
    packsNeeded: suspend (List<String>) -> Set<String>,
    onPick: (String) -> Unit,
) {
    val all = remember { TranslationLanguages.all }
    // Null until loaded: the list waits for it, so Recent doesn't push the list down once shown.
    var recent by remember { mutableStateOf<List<String>?>(null) }
    var packs by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(recentTargets, packsNeeded) {
        recent = recentTargets().filter { code -> all.any { it.code == code } }
        packs = packsNeeded(all.map { it.code })
    }
    var query by remember { mutableStateOf("") }
    val shown = remember(query, recent) { recent?.let { toListRows(query, it) }.orEmpty() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search languages") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag(TRANSLATE_SEARCH_TAG),
        )
        LazyColumn(Modifier.heightIn(max = 240.dp)) {
            items(shown, key = { it.key }) { row ->
                when (row) {
                    is ToRow.Header -> Text(
                        row.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.animateItem().padding(top = 8.dp, bottom = 4.dp),
                    )

                    is ToRow.Language -> OptionRow(
                        text = languageName(row.code),
                        selected = selected == row.code,
                        tag = TO_OPTION_TAG + row.code,
                        trailing = if (row.code in packs) "pack needed" else null,
                        onClick = { onPick(row.code) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

sealed interface ToRow {
    val key: String

    data class Header(val title: String) : ToRow {
        override val key get() = "header:$title"
    }

    /** [recent]: in the Recent section, so its key differs from the same language under All. */
    data class Language(val code: String, val recent: Boolean = false) : ToRow {
        override val key get() = if (recent) "recent:$code" else code
    }
}

/** Without a [query]: Recent then All languages. With one: the languages whose name or code matches. */
fun toListRows(query: String, recent: List<String>): List<ToRow> {
    val q = query.trim()
    if (q.isNotEmpty()) {
        return TranslationLanguages.all
            .filter {
                it.englishName.contains(q, ignoreCase = true) ||
                    it.nativeName.contains(q, ignoreCase = true) ||
                    it.code.equals(q, ignoreCase = true)
            }
            .map { ToRow.Language(it.code) }
    }
    return buildList {
        if (recent.isNotEmpty()) {
            add(ToRow.Header("Recent"))
            recent.forEach { add(ToRow.Language(it, recent = true)) }
            add(ToRow.Header("All languages"))
        }
        TranslationLanguages.all.forEach { add(ToRow.Language(it.code)) }
    }
}
