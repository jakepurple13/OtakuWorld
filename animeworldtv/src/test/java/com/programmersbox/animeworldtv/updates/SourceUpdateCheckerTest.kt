package com.programmersbox.animeworldtv.updates

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpExternalApiServicesCatalog
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.NativeCatalogs
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.OtakuWorldCatalog
import com.programmersbox.kmpuiviews.utils.NotificationLogo
import com.programmersbox.kmpuiviews.workers.SourceUpdateChecker
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val PACKAGE = "com.example.extension"

/** The look for new versions of extensions, in a process that WorkManager started. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SourceUpdateCheckerTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val sources = SourceRepository()
    private var packageLoads = 0

    private fun source(name: String, packageName: String, catalog: KmpExternalApiServicesCatalog? = null) = KmpSourceInformation(
        apiService = object : KmpApiService {
            override val baseUrl = "https://example.com"
            override val serviceName = name
        },
        name = name,
        icon = null,
        packageName = packageName,
        catalog = catalog,
    )

    private val packageSource = source("Package", PACKAGE, object : KmpExternalApiServicesCatalog {
        override val name = "Repo"
        override val hasRemoteSources = true
        override suspend fun initialize() = Unit
        override fun getSources() = emptyList<KmpSourceInformation>()
        override suspend fun getRemoteSources() = listOf(KmpRemoteSources("Package", PACKAGE, "2.0.0", "", "", emptyList()))
    })

    private val packages = object : KmpExternalCustomApiServicesCatalog {
        override val name = "Packages"
        override val hasRemoteSources = false
        override suspend fun initialize() {
            packageLoads++
        }

        override fun getSources() = listOf(packageSource)
    }

    private fun titlesAfterCheck(): List<String> {
        shadowOf(context.packageManager).installPackage(
            PackageInfo().apply {
                packageName = PACKAGE
                versionName = "1.0.0"
            }
        )
        val loader = SourceLoader(context, context, "anime", sources, NativeCatalogs(listOf(packages)))
        val catalog = OtakuWorldCatalog("OtakuWorld", MockEngine { respond("[]") })
        val worker = TestListenableWorkerBuilder<SourceUpdateChecker>(context).setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                SourceUpdateChecker(appContext, workerParameters, NotificationLogo(android.R.drawable.ic_menu_add), sources, loader, catalog)
        }).build()
        runBlocking { withTimeout(10_000) { worker.doWork() } }
        return shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
            .map { it.extras.getCharSequence(Notification.EXTRA_TITLE).toString() }
    }

    @Test
    fun an_update_of_a_package_is_found_when_a_saved_script_is_there_first() {
        sources.addSource(source("Script", "js.script"))

        assertEquals(listOf("Package has an update!", "Sources have updates!"), titlesAfterCheck().sorted())
        assertEquals(1, packageLoads)
    }

    @Test
    fun packages_that_have_loaded_are_not_loaded_again() {
        sources.setSources(listOf(packageSource))

        assertEquals(listOf("Package has an update!", "Sources have updates!"), titlesAfterCheck().sorted())
        assertEquals(0, packageLoads)
    }
}
