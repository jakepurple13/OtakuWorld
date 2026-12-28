package com.programmersbox.uiviews

import android.app.assist.AssistContent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.ReportDrawn
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.jsextensionloader.ExtensionDiscovery
import com.programmersbox.jsextensionloader.JSExtensionLoader
import com.programmersbox.jsextensionloader.JsExtensionRepository
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.EXTRA_CANCEL_NOTIFICATION_ID
import com.programmersbox.kmpuiviews.domain.shouldShowWhatsNew
import com.programmersbox.kmpuiviews.versionCode
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.repository.JsExtensionSourceBridge
import com.programmersbox.kmpuiviews.repository.SetupRepository
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.DeepLinks
import com.programmersbox.sharedcomponents.repository.ChangingSettingsRepository
import com.programmersbox.uiviews.presentation.navigation.HomeNav
import com.programmersbox.uiviews.utils.currentDetailsUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

abstract class BaseMainActivity : FragmentActivity() {

    protected val genericInfo: GenericInfo by inject()
    private val navigationActions by inject<NavigationActions>()
    private val customPreferences by inject<ComposeSettingsDsl>()
    private val changingSettingsRepository: ChangingSettingsRepository by inject()
    private val dataStoreHandling: DataStoreHandling by inject()
    private val setupRepository by inject<SetupRepository>()
    private val sourceRepository by inject<SourceRepository>()
    private val jsExtensionLoader by inject<JSExtensionLoader>()
    private val jsExtensionRepository by inject<JsExtensionRepository>()
    private val jsExtensionDiscovery by inject<ExtensionDiscovery>()
    private val jsExtensionSourceBridge by inject<JsExtensionSourceBridge>()
    private val deepLinks by inject<DeepLinks>()

    protected open val showExamples: Boolean = false
    protected open val skipOnboarding: Boolean = false

    protected abstract fun onCreate()

    @Composable
    protected open fun BottomBarAdditions() = Unit

    /** Wraps the whole app, so an XR device can provide a spatial layout to it. */
    @Composable
    protected open fun SpatialHost(content: @Composable () -> Unit) = content()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupRepository.setup(lifecycleScope)
        onCreate()

        enableEdgeToEdge()

        // Forces Koin to construct this lazy single now, starting its reactive
        // JsExtensionRepository -> SourceRepository mirroring for the process lifetime.
        // by inject<T>() only resolves on first access - it is never referenced elsewhere.
        jsExtensionSourceBridge.let { }

        if (showExamples) {
            lifecycleScope.launch(Dispatchers.Default) {
                setUpExampleSources(
                    sourceType = genericInfo.sourceType,
                    sourceRepository = sourceRepository,
                    currentService = dataStoreHandling.currentService,
                    onRegisterFailure = { Log.e("BaseMainActivity", "Failed to load bundled JS extension", it) },
                ) { sourceId ->
                    jsExtensionDiscovery.scanBundledResources()
                        .firstOrNull { it.sourceId == sourceId }
                        ?.let { source ->
                            val extension = jsExtensionLoader.load(source.scriptText, source.fileName, source.companionManifestJson)
                            jsExtensionRepository.register(extension)
                        }
                }
            }
        }

        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        changingSettingsRepository
            .showInsets
            .onEach {
                if (it) {
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                } else {
                    insetsController.hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            .launchIn(lifecycleScope)

        lifecycleScope.launch {
            if (skipOnboarding) {
                dataStoreHandling.hasGoneThroughOnboarding.set(true)
            } else if (dataStoreHandling.hasGoneThroughOnboarding.getOrNull() == false) {
                navigationActions.toOnboarding()
                // A fresh install must never show What's new.
                this@BaseMainActivity.versionCode.toLongOrNull()?.let { dataStoreHandling.lastSeenVersionCode.set(it) }
            } else {
                val current = this@BaseMainActivity.versionCode.toLongOrNull()
                if (current != null) {
                    val last = dataStoreHandling.lastSeenVersionCode.get()
                    // A deep-link launch defers What's new (and the stored code) to the next normal launch.
                    if (intent.data == null) {
                        if (shouldShowWhatsNew(last, current)) navigationActions.whatsNewAfterUpdate()
                        dataStoreHandling.lastSeenVersionCode.set(current)
                    } else if (last == -1L) {
                        dataStoreHandling.lastSeenVersionCode.set(current)
                    }
                }
            }
        }

        cancelNotificationFrom(intent)
        // The navigation back stack is a singleton that survives recreation, so a rotation or theme
        // change must not push the deep link again
        if (savedInstanceState == null) intent.data?.let { handleDeepLink(it) }

        setContent {
            SpatialHost {
                HomeNav(
                    activity = this,
                    customPreferences = customPreferences,
                    bottomBarAdditions = { BottomBarAdditions() }
                )
            }
            ReportDrawn()
        }
    }

    override fun onProvideAssistContent(outContent: AssistContent?) {
        super.onProvideAssistContent(outContent)
        outContent?.webUri = currentDetailsUrl.toUri()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        cancelNotificationFrom(intent)
        intent.data?.let { handleDeepLink(it) }
    }

    // Notification actions don't auto-cancel, so their deep links carry the id to cancel.
    // A relaunch from Recents replays the original intent, which could cancel a newer notification
    // with the same id, so skip it and drop the extra once handled.
    private fun cancelNotificationFrom(intent: Intent) {
        if (!intent.hasExtra(EXTRA_CANCEL_NOTIFICATION_ID)) return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            NotificationManagerCompat.from(this).cancel(intent.getIntExtra(EXTRA_CANCEL_NOTIFICATION_ID, 0))
        }
        intent.removeExtra(EXTRA_CANCEL_NOTIFICATION_ID)
    }

    private fun handleDeepLink(uri: Uri) {
        val request = DeepLinkRequest(uri.toString())

        println("[DEEP LINK]: $request")

        for (i in deepLinks.deepLinkMatching) {
            i.match(request)?.let { match ->
                println("[DEEP LINK]: $match")
                navigationActions.navigate(match.key)
                break
            }
        }
    }
}