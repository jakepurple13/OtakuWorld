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
            ::Triple,
        )
            // DataStore emits on every write; the same input must not pick another random source
            .distinctUntilChanged()
            .transform { (service, sources, hasLoaded) ->
                val source = sources.find { it.apiService.serviceName == service }
                    ?: when {
                        hasLoaded -> fallbackSource(sources)
                        service == null -> sources.filter { it.catalog == null }.randomOrNull()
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
     * sources don't switch it.
     */
    private fun fallbackSource(sources: List<KmpSourceInformation>): KmpSourceInformation? {
        // Placeholders for extensions that couldn't load are only a last resort
        val candidates = sources.filterNot { it.apiService.notWorking }.ifEmpty { sources }
        return candidates.find { it.apiService.serviceName == currentName() }
            // Mihon, Aniyomi and CloudStream sources all have a catalog
            ?: candidates.filter { it.catalog == null }.randomOrNull()
            ?: candidates.randomOrNull()
    }

    private fun currentName() = currentSourceRepository.asFlow().value?.serviceName

    private fun isCurrentInstalled() = sourceRepository.list.any { it.apiService.serviceName == currentName() }
}
