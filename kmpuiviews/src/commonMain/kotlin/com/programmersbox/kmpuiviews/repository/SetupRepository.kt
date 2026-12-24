package com.programmersbox.kmpuiviews.repository

import androidx.compose.ui.text.intl.Locale
import com.programmersbox.datastore.DataStoreHandling
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.telemetry.TelemetrySourceNamer
import com.programmersbox.telemetry.events.SourceSelected
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.Analytics
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.SourceOrder
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.domain.SearchLanguages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transform

class SetupRepository(
    private val sourceRepository: SourceRepository,
    private val itemDao: ItemDao,
    private val dataStoreHandling: DataStoreHandling,
    private val appUpdateRepository: AppUpdateRepository,
    private val currentSourceRepository: CurrentSourceRepository,
    private val analytics: Analytics = NoOpAnalytics,
    private val sourceNamer: TelemetrySourceNamer? = null,
    private val genericInfo: KmpGenericInfo? = null,
) {
    fun setup(scope: CoroutineScope, deviceLanguage: String = Locale.current.language) {
        // The stored source at startup is not a choice; only later changes are
        dataStoreHandling.currentService.asFlow()
            .distinctUntilChanged()
            .drop(1)
            .filterNotNull()
            .onEach { analytics.log(SourceSelected(sourceNamer?.name(it) ?: it, genericInfo?.sourceType.orEmpty())) }
            .launchIn(scope)

        sourceRepository
            .sources
            .onEach {
                it.forEachIndexed { index, sourceInformation ->
                    itemDao.insertSourceOrder(
                        SourceOrder(
                            source = sourceInformation.packageName,
                            name = sourceInformation.apiService.serviceName,
                            order = index
                        )
                    )
                }
            }
            .launchIn(scope)

        combine(
            dataStoreHandling
                .currentService
                .asFlow(),
            sourceRepository.sources,
            sourceRepository.hasLoaded,
            ::Triple,
        )
            // DataStore emits on every write
            .distinctUntilChanged()
            .transform { (service, sources, hasLoaded) ->
                // Placeholders, such as for extensions that couldn't load, have nothing to show
                val working = sources.filterNot { it.apiService.notWorking }
                val source = working.find { it.apiService.serviceName == service }
                    ?: when {
                        hasLoaded -> fallbackSource(working, deviceLanguage)
                        service == null -> fallbackSource(working.filter { it.catalog == null }, deviceLanguage)
                        // Until the first load finishes, the stored source may still arrive
                        else -> null
                    }
                // None is only certain once the first load finished
                if (source != null || hasLoaded) emit(source)
            }
            // The Extensions screen can make another source current. When that one is removed, repeat the last pick.
            .distinctUntilChanged { old, new -> old == new && isCurrentInstalled() }
            .onEach { currentSourceRepository.emit(it?.apiService) }
            .launchIn(scope)

        // check() fills offered (badges, Settings card, About row) and keeps updateAppCheck in sync
        scope.launch { appUpdateRepository.check() }
    }

    /**
     * Stands in while no source is stored or the stored one isn't installed; null with no sources. The pick is never stored,
     * so a stored source is used again when it returns. Keeps the current source while it is installed, so changes to other
     * sources don't switch it. Otherwise it is the first in the device language, with sources that have no catalog first
     * (Mihon, Aniyomi and CloudStream sources all have one).
     */
    private fun fallbackSource(sources: List<KmpSourceInformation>, deviceLanguage: String): KmpSourceInformation? =
        sources.find { it.apiService.serviceName == currentName() }
            ?: sources.minWithOrNull(
                compareBy({ it.catalog != null }, { !it.apiService.language.covers(deviceLanguage) })
            )

    private fun String?.covers(deviceLanguage: String) =
        this == SearchLanguages.ALL || this?.substringBefore('-') == deviceLanguage

    private fun currentName() = currentSourceRepository.asFlow().value?.serviceName

    private fun isCurrentInstalled() =
        sourceRepository.list.any { it.apiService.serviceName == currentName() && !it.apiService.notWorking }
}
