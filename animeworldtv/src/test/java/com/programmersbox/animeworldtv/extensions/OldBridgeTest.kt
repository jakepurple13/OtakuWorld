package com.programmersbox.animeworldtv.extensions

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.FeatureInfo
import android.content.pm.PackageInfo
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.kmpextensionloader.ANIYOMI_BRIDGE
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpUntrustedApiService
import com.programmersbox.kmpmodels.NativeCatalogs
import com.programmersbox.kmpmodels.SourceRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the old bridges do when they are made can end the app. */
class OldBridge {
    init {
        made++
    }

    companion object {
        var made = 0
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class OldBridgeTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val sources = SourceRepository()

    private val native = object : KmpExternalCustomApiServicesCatalog {
        override val name = "Aniyomi"
        override val hasRemoteSources = true
        override suspend fun initialize() = Unit
        override fun getSources() = emptyList<KmpSourceInformation>()
    }

    @Before
    fun setUp() {
        OldBridge.made = 0
    }

    private fun install(name: String) = shadowOf(context.packageManager).installPackage(
        PackageInfo().apply {
            packageName = name
            reqFeatures = arrayOf(FeatureInfo().apply { this.name = "programmersbox.otaku.extension.anime" })
            applicationInfo = ApplicationInfo().apply {
                packageName = name
                sourceDir = "$name.apk"
                metaData = Bundle().apply {
                    putString("programmersbox.otaku.name", "Aniyomi Bridge")
                    putString("programmersbox.otaku.class", OldBridge::class.java.name)
                }
            }
        }
    )

    private fun load(vararg catalogs: KmpExternalCustomApiServicesCatalog) =
        SourceLoader(context, context, "anime", sources, NativeCatalogs(catalogs.toList())).load()

    @Test
    fun the_aniyomi_bridge_never_runs_but_can_be_uninstalled() {
        install(ANIYOMI_BRIDGE)
        load(native)
        assertEquals(0, OldBridge.made)
        val bridge = sources.list.single()
        assertEquals("Aniyomi Bridge", bridge.name)
        assertEquals(ANIYOMI_BRIDGE, bridge.packageName)
        assertFalse((bridge.apiService as KmpUntrustedApiService).canTrust)
    }

    @Test
    fun the_manga_bridges_stay_out_of_the_list() {
        install("com.programmersbox.tachiyomibridge")
        install("com.programmersbox.customtachiyomibridge")
        load(native)
        assertEquals(0, OldBridge.made)
        assertEquals(emptyList<KmpSourceInformation>(), sources.list)
    }

    @Test
    fun an_app_without_its_own_runtime_still_runs_them() {
        install(ANIYOMI_BRIDGE)
        load()
        assertEquals(1, OldBridge.made)
    }

    @Test
    fun every_other_extension_runs() {
        install("com.programmersbox.kawaiifu")
        load(native)
        assertEquals(1, OldBridge.made)
    }
}
