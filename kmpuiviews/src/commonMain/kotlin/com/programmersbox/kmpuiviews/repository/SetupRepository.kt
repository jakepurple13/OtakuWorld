package com.programmersbox.kmpuiviews.repository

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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach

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
    fun setup(scope: CoroutineScope) {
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
        ) { service, sources, hasLoaded ->
            // hasLoaded only matters for a stored choice. Without one its change must not pick another random source.
            Triple(service, sources, hasLoaded || service == null)
        }
            .distinctUntilChanged()
            .mapNotNull { (service, sources, hasLoaded) ->
                if (service == null) {
                    sources
                        .filter { c -> c.catalog == null }
                        .randomOrNull()
                } else {
                    sources.find { it.apiService.serviceName == service }
                        // Until the first load finishes, the stored source may still arrive
                        ?: if (hasLoaded) fallbackSource(sources) else null
                }
            }
            .distinctUntilChanged()
            .onEach { currentSourceRepository.emit(it.apiService) }
            .launchIn(scope)

        // check() fills offered (badges, Settings card, About row) and keeps updateAppCheck in sync
        scope.launch { appUpdateRepository.check() }
    }

    /**
     * Stands in while the stored source isn't installed. The stored name stays, so that source is used again when it returns.
     * Keeps the current source while it is installed, so changes to other sources don't switch it.
     */
    private fun fallbackSource(sources: List<KmpSourceInformation>): KmpSourceInformation? {
        // Placeholders for extensions that couldn't load are only a last resort
        val working = sources.filterNot { it.apiService.notWorking }
        val currentName = currentSourceRepository.asFlow().value?.serviceName
        return working.find { it.apiService.serviceName == currentName }
            // Mihon, Aniyomi and CloudStream sources all have a catalog
            ?: working.filter { it.catalog == null }.randomOrNull()
            ?: working.randomOrNull()
            ?: sources.randomOrNull()
    }
}