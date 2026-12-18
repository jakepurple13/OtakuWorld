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
        ) { service, _ -> service }
            .mapNotNull {
                if (it == null) {
                    sourceRepository
                        .list
                        .filter { c -> c.catalog == null }
                        .randomOrNull()
                } else {
                    sourceRepository.toSourceByApiServiceName(it)
                }
            }
            .distinctUntilChanged()
            .onEach { currentSourceRepository.emit(it.apiService) }
            .launchIn(scope)

        // check() fills offered (badges, Settings card, About row) and keeps updateAppCheck in sync
        scope.launch { appUpdateRepository.check() }
    }
}