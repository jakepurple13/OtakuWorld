package com.programmersbox.animeworldtv.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExtensionOff
import androidx.compose.material.icons.filled.Movie
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.extensions.AppIcons
import com.programmersbox.animeworldtv.extensions.AppId
import com.programmersbox.animeworldtv.extensions.InstalledIcon
import com.programmersbox.animeworldtv.shell.GoBackMessage
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpUntrustedApiService
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.IncognitoNames
import com.programmersbox.kmpuiviews.repository.IncognitoRepository
import com.programmersbox.kmpuiviews.repository.ListRepository
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject

/** Makes the package or the address of a title [key] incognito. */
internal suspend fun IncognitoRepository.turnOn(key: String, name: String) {
    addIncognito(key, name)
    // Adding leaves a row that is already there as it is
    updateIncognito(key, true)
}

/** Everything else is the address of a title. */
private fun isPackage(key: String) = '/' !in key && '.' in key

/** The extensions behind one switch, each with its sources. */
private class SourceSwitch(val extensions: List<List<KmpSourceInformation>>) {
    val key = extensions.first().first().packageName
    val name = extensionName(extensions.first())
    val packages = extensions.map { it.first().packageName }
    val serviceNames = extensions.flatten().map { it.apiService.serviceName }.toSet()

    /** The extensions that [name] doesn't tell, by their packages if they have the same name. */
    fun others(): String? = extensions.drop(1).joinToString { sources ->
        extensionName(sources).takeIf { it != name } ?: sources.first().packageName
    }.ifEmpty { null }

    fun isOn(hidden: IncognitoNames) = serviceNames.any { it in hidden.sources }
}

/**
 * One switch for each extension that runs. Those with a source of the same name share one: only that name is kept of what
 * was watched, so none of them can be incognito alone.
 */
private fun List<KmpSourceInformation>.switches(): List<SourceSwitch> =
    filterNot { it.apiService.notWorking || it.apiService is KmpUntrustedApiService }
        .groupBy { it.packageName }
        .values
        .fold(emptyList<SourceSwitch>()) { switches, sources ->
            val extension = SourceSwitch(listOf(sources))
            val (same, others) = switches.partition { switch -> switch.serviceNames.any { it in extension.serviceNames } }
            others + SourceSwitch(same.flatMap { it.extensions } + extension.extensions)
        }
        .sortedBy { it.name.lowercase() }

/** Those that are on without being one of [switches]: titles, and extensions that are gone. */
private fun List<IncognitoSource>.besides(switches: List<SourceSwitch>): List<IncognitoSource> {
    val installed = switches.flatMap { it.packages + it.serviceNames }.toSet()
    return filter { it.isIncognito && it.source !in installed }
}

/** How many switches of [IncognitoPage] are on. Null until that is known. */
@Composable
internal fun incognitoCount(): Int? {
    val sources by koinInject<SourceRepository>().sources.collectAsState()
    val marks = koinInject<ItemDao>().stored { getAllIncognitoSources() } ?: return null
    val hidden = koinInject<FavoritesRepository>().stored { incognitoNames() } ?: return null
    return remember(sources, marks, hidden) {
        val switches = sources.switches()
        switches.count { it.isOn(hidden) } + marks.besides(switches).size
    }
}

/** @param locked what is in a locked list, whatever other list it is in too. Null if that can't be read. */
private class TitleNames(private val locked: Set<String>?) {
    fun of(row: IncognitoSource, isPackage: Boolean): String = when {
        // Also what looks like a package can be the address of a title
        locked == null -> if (isPackage) "An extension" else "A title"
        row.source in locked -> "A title"
        else -> row.name
    }
}

/** Null until the lists are read. While that fails, any title may be in a locked one. */
@Composable
private fun ListRepository.titleNames(): TitleNames? {
    val names by produceState<TitleNames?>(null, this) {
        getAllLists()
            .map { lists -> lists.filter { it.item.useBiometric }.flatMapTo(mutableSetOf()) { list -> list.list.map { it.url } } }
            .readAgain(onError = { value = TitleNames(locked = null) })
            .collect { value = TitleNames(it) }
    }
    return names
}

/** What isn't kept in the history: a switch for every source, and one for each title that was made incognito. */
@Composable
fun IncognitoPage(
    itemDao: ItemDao,
    sourceRepository: SourceRepository,
    favoritesRepository: FavoritesRepository,
    incognitoRepository: IncognitoRepository,
    listRepository: ListRepository,
) {
    val sources by sourceRepository.sources.collectAsState()
    val hasLoaded by sourceRepository.hasLoaded.collectAsState()
    val marks = itemDao.stored { getAllIncognitoSources() }
    // The rule that the other pages hide by
    val hidden = favoritesRepository.stored { incognitoNames() }
    val save = rememberSave()

    val titleNames = listRepository.titleNames()
    val context = LocalContext.current
    val icons = remember(context) { AppIcons(context.applicationContext) }

    val switches = remember(sources) { sources.switches() }
    // Those that were on since the page opened, so that one can be turned on again
    val seen = remember { mutableMapOf<String, IncognitoSource>() }
    val others = remember(marks, switches) {
        marks.orEmpty().filter { it.isIncognito }.associateByTo(seen) { it.source }
        seen.values.toList().besides(switches)
    }
    val isKnown = hasLoaded && marks != null && hidden != null
    if (isKnown && switches.isEmpty() && others.isEmpty()) return GoBackMessage("No sources are installed")

    // By what they show, or their order would tell something about a name
    val otherRows = if (titleNames == null || marks == null) emptyList() else others.map { other ->
        val key = other.source
        val isPackage = isPackage(key)
        SwitchRow(
            key = key,
            title = titleNames.of(other, isPackage),
            detail = if (isPackage) {
                "Its extension isn't installed or doesn't run. While this is on, everything without a source is hidden."
            } else {
                listOfNotNull("Title", key.toUri().host).joinToString(" · ")
            },
            image = { Icon(if (isPackage) Icons.Default.ExtensionOff else Icons.Default.Movie, contentDescription = null) },
            on = marks.any { it.source == key && it.isIncognito },
        ) { on ->
            save {
                // The phone takes any row of a title for incognito, so none stays
                if (on) incognitoRepository.turnOn(key, other.name) else incognitoRepository.removeIncognito(key)
            }
        }
    }.sortedWith(compareBy({ !isPackage(it.key) }, { it.title.lowercase() }))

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
                val names = switches.groupingBy { it.name }.eachCount()
                switches.map { switch ->
                    SwitchRow(
                        key = switch.key,
                        title = switch.name,
                        detail = listOfNotNull(
                            switch.key.takeIf { names.getValue(switch.name) > 1 },
                            switch.others()?.let { "Also for $it, because they share the name of a source" },
                        ).joinToString(" · ").ifEmpty { null },
                        image = { InstalledIcon(AppId(switch.key, version = ""), iconUrl = "", icons) },
                        on = switch.isOn(hidden),
                    ) { on ->
                        save {
                            if (on) {
                                switch.extensions.map { it.first() }
                                    .forEach { incognitoRepository.turnOn(it.packageName, it.apiService.serviceName) }
                            } else {
                                // One can also be incognito by the name of its source
                                (switch.packages + switch.serviceNames).distinct().forEach { incognitoRepository.updateIncognito(it, false) }
                            }
                        }
                    }
                } + otherRows
            },
            modifier = Modifier.padding(start = TvSizes.ContentStart - RowInset, end = TvSizes.SafeX - RowInset),
        )
    }
}
