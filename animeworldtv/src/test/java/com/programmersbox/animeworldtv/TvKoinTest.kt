package com.programmersbox.animeworldtv

import android.app.Application
import android.content.Context
import android.graphics.drawable.Drawable
import androidx.datastore.core.DataStore
import androidx.lifecycle.SavedStateHandle
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.programmersbox.anime.shared.cast.CastMediaServer
import com.programmersbox.anime.shared.videos.VideoViewerRoute
import com.programmersbox.animeworldtv.shell.tvNavGraph
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.di.kmpModule
import com.programmersbox.kmpuiviews.domain.aimodel.ExitReasons
import com.programmersbox.kmpuiviews.domain.aimodel.LlmRuntime
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.workers.WorkerIcon
import com.programmersbox.telemetry.android.androidTelemetryModule
import com.programmersbox.uiviews.di.androidViewModels
import com.programmersbox.uiviews.di.appModules
import com.programmersbox.uiviews.di.kmpInterop
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.test.verify.verify
import java.io.File

class TvKoinTest {

    @Test
    fun tv_modules_verify() {
        module {
            includes(
                tvAppModule,
                kmpModule,
                tvNavGraph(),
                appModules,
                androidViewModels,
                kmpInterop,
                androidTelemetryModule(printToConsole = false),
            )
        }.verify(
            extraTypes = listOf(
                // Supplied by androidContext() and WorkManager
                Context::class,
                Application::class,
                WorkerParameters::class,
                // Passed by the screen that opens the view model
                Screen.GlobalSearchScreen::class,
                Screen.SourceSearchScreen::class,
                Screen.DetailsScreen.Details::class,
                Screen.CustomListScreen.CustomListItem::class,
                Screen.DictionaryScreen.Form::class,
                SavedStateHandle::class,
                // Constructor parameters that the definitions fill by hand in their lambda (verify() only reads constructors)
                BuildType::class,
                CoroutineScope::class,
                DataStore::class,
                Drawable::class,
                ExitReasons::class,
                File::class,
                Flow::class,
                Function0::class,
                Function2::class,
                Function3::class,
                HttpClientEngine::class,
                LlmRuntime::class,
                OkHttpClient::class,
                WorkManager::class,
                WorkerIcon::class,
                Boolean::class,
            )
        )
    }

    @Test
    fun tv_modules_have_no_phone_video_list_or_casting() =
        assertEquals(emptyList<String>(), (tvAppModule.allKeys() + tvNavGraph().allKeys()).filter(::isPhoneOnly))

    // Guards the test above: proves the search text finds these definitions
    @Test
    fun phone_only_definitions_are_found() {
        val phone = module {
            single { CastMediaServer(get(), { null }) }
            navigation<VideoViewerRoute> { }
        }
        assertEquals(2, phone.allKeys().count(::isPhoneOnly))
    }

    private fun isPhoneOnly(key: String) = "VideoViewerRoute" in key || "anime.shared.cast." in key

    /** The definition keys of this module and everything it includes. */
    @OptIn(KoinInternalApi::class)
    private fun Module.allKeys(): List<String> = mappings.keys.toList() + includedModules.flatMap { it.allKeys() }
}
