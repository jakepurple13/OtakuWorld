package com.programmersbox.kmpuiviews.di

import androidx.datastore.core.DataStore
import androidx.lifecycle.SavedStateHandle
import com.programmersbox.kmpextensionloader.ApkExtensionStore
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.PlatformGenericInfo
import com.programmersbox.kmpuiviews.domain.aimodel.ModelChoiceMigration
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.presentation.navigation.buildKmpGraph
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotIndex
import com.programmersbox.kmpuiviews.workers.WorkerIcon
import com.programmersbox.kmpuiviews.tabs.TabNavigation3Actions
import com.programmersbox.kmpuiviews.tabs.TabPrefsSnapshot
import com.programmersbox.kmpuiviews.tabs.desktopTabsModule
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.telemetry.noOpTelemetryModule
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule
import org.koin.dsl.module
import org.koin.test.verify.verify
import java.io.File
import kotlin.test.Test

class KoinGraphTest {

    @Test
    fun kmp_modules_verify() {
        module {
            includes(kmpModule, buildKmpGraph(), noOpTelemetryModule(printToConsole = false), desktopTabsModule)
        }.verify(
            extraTypes = listOf(
                // Supplied by each app (DesktopUi: appConfig() and genericInfo(this).bindsPlatformGenericInfo())
                PlatformGenericInfo::class,
                KmpGenericInfo::class,
                AppConfig::class,
                // Only Android has model files to move
                ModelChoiceMigration::class,
                // Element types of List<T> parameters that are filled with getAll() or an explicit list
                KmpExternalCustomApiServicesCatalog::class,
                SummaryEngineId::class,
                ApkExtensionStore::class,
                // Constructor parameters that the definitions fill by hand in their lambda (verify() only reads constructors)
                Flow::class,
                Function0::class,
                Function2::class,
                Function3::class,
                Map::class,
                File::class,
                BergamotIndex::class,
                CoroutineScope::class,
                DataStore::class,
                HttpClientEngine::class,
                SavedStateHandle::class,
                SerializersModule::class,
                Json::class,
                WorkerIcon::class,
                TabNavigation3Actions::class,
                TabPrefsSnapshot::class,
                // ReleaseNotesBuildInfo is built by hand in each platform module
                Boolean::class,
            )
        )
    }
}
