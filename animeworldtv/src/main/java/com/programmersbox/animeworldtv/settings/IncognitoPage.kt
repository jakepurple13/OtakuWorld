package com.programmersbox.animeworldtv.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.ExtensionOff
import androidx.compose.material.icons.filled.Movie
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.shell.GoBackMessage
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpUntrustedApiService
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.IncognitoRepository

/** Makes the package or the address of a title [key] incognito. */
internal suspend fun IncognitoRepository.turnOn(key: String, name: String) {
    addIncognito(key, name)
    // Adding leaves a row that is already there as it is
    updateIncognito(key, true)
}

private fun isTitle(key: String) = '/' in key

/**
 * One switch for each extension that runs. Those with a source of the same name share one: only that name is kept of what
 * was watched, so none of them can be incognito alone.
 */
private fun List<KmpSourceInformation>.switches(): List<List<KmpSourceInformation>> =
    filterNot { it.apiService.notWorking || it.apiService is KmpUntrustedApiService }
        .groupBy { it.packageName }
        .values
        .fold(emptyList<List<KmpSourceInformation>>()) { switches, sources ->
            val names = sources.map { it.apiService.serviceName }.toSet()
            val (same, others) = switches.partition { all -> all.any { it.apiService.serviceName in names } }
            others.plusElement(same.flatten() + sources)
        }
        .sortedBy { extensionName(it).lowercase() }

/** What isn't kept in the history: a switch for every source, and one for each title that was made incognito. */
@Composable
fun IncognitoPage(
    itemDao: ItemDao,
    sourceRepository: SourceRepository,
    favoritesRepository: FavoritesRepository,
    incognitoRepository: IncognitoRepository,
) {
    val sources by sourceRepository.sources.collectAsState()
    val hasLoaded by sourceRepository.hasLoaded.collectAsState()
    val marks = itemDao.stored { getAllIncognitoSources() }
    // The rule that the other pages hide by
    val hidden = favoritesRepository.stored { incognitoNames() }
    val save = rememberSave()

    val switches = remember(sources) { sources.switches() }
    // Those that were on since the page opened, so that one can be turned on again
    val seen = remember { mutableMapOf<String, IncognitoSource>() }
    val others = remember(marks, switches) {
        val installed = switches.flatten().flatMap { listOf(it.packageName, it.apiService.serviceName) }.toSet()
        marks.orEmpty().filter { it.isIncognito }.associateByTo(seen) { it.source }
        seen.values.filter { it.source !in installed }.sortedWith(compareBy({ isTitle(it.source) }, { it.name.lowercase() }))
    }
    val isKnown = hasLoaded && marks != null && hidden != null
    if (isKnown && switches.isEmpty() && others.isEmpty()) return GoBackMessage("No sources are installed")

    Column(Modifier.padding(top = TvSizes.SafeY)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = TvSizes.ContentStart, end = TvSizes.SafeX, bottom = 8.dp),
        ) {
            Text("Incognito", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "History, Continue watching and the daily overview leave these out, and their episodes aren't marked as watched. " +
                    "Favorites from an incognito source can't be added or removed.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SettingsRows(
            rows = if (!isKnown) emptyList() else {
                val names = switches.groupingBy(::extensionName).eachCount()
                switches.map { switch ->
                    val packages = switch.distinctBy { it.packageName }
                    val name = extensionName(switch)
                    SwitchRow(
                        key = packages.first().packageName,
                        title = name,
                        detail = packages.first().packageName.takeIf { names.getValue(name) > 1 },
                        icon = Icons.Default.Extension,
                        on = switch.any { it.apiService.serviceName in hidden.sources },
                    ) { on ->
                        save {
                            if (on) {
                                packages.forEach { incognitoRepository.turnOn(it.packageName, it.apiService.serviceName) }
                            } else {
                                // One can also be incognito by the name of its source
                                switch.flatMap { listOf(it.packageName, it.apiService.serviceName) }.distinct()
                                    .forEach { incognitoRepository.updateIncognito(it, false) }
                            }
                        }
                    }
                } + others.map { other ->
                    val key = other.source
                    val isTitle = isTitle(key)
                    SwitchRow(
                        key = key,
                        title = other.name,
                        detail = if (isTitle) {
                            listOfNotNull("Title", key.toUri().host).joinToString(" · ")
                        } else {
                            "Its extension isn't installed or doesn't run. While this is on, everything without a source is hidden."
                        },
                        icon = if (isTitle) Icons.Default.Movie else Icons.Default.ExtensionOff,
                        on = marks.any { it.source == key && it.isIncognito },
                    ) { on ->
                        save {
                            when {
                                on -> incognitoRepository.turnOn(key, other.name)
                                // The phone takes any row of a title for incognito
                                isTitle -> incognitoRepository.removeIncognito(key)
                                else -> incognitoRepository.updateIncognito(key, false)
                            }
                        }
                    }
                }
            },
            modifier = Modifier.padding(start = TvSizes.ContentStart - RowInset, end = TvSizes.SafeX - RowInset),
        )
    }
}
