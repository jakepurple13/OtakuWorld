package com.programmersbox.animeworldtv

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.programmersbox.animeworldtv.about.WantedUpdate
import com.programmersbox.animeworldtv.link.LinkHost
import com.programmersbox.animeworldtv.link.LinkTyping
import com.programmersbox.animeworldtv.link.PhonePlayback
import com.programmersbox.animeworldtv.account.AccountWork
import com.programmersbox.animeworldtv.setup.SetupPages
import com.programmersbox.animeworldtv.setup.SetupReceiver
import com.programmersbox.animeworldtv.setup.TvFront
import com.programmersbox.animeworldtv.shell.TvRoot
import com.programmersbox.animeworldtv.shell.goToAppUpdate
import com.programmersbox.animeworldtv.shell.goToDailyOverview
import com.programmersbox.animeworldtv.ui.TvAppearance
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.jsextensionloader.ExtensionDiscovery
import com.programmersbox.jsextensionloader.JSExtensionLoader
import com.programmersbox.jsextensionloader.JsExtensionRepository
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.repository.JsExtensionSourceBridge
import com.programmersbox.kmpuiviews.repository.SetupRepository
import com.programmersbox.supabaseintegration.sync.SyncManager
import com.programmersbox.uiviews.GenericInfo
import com.programmersbox.uiviews.setUpExampleSources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.android.inject

class MainActivity : FragmentActivity() {

    private val genericInfo by inject<GenericInfo>()
    private val dataStoreHandling by inject<DataStoreHandling>()
    private val setupRepository by inject<SetupRepository>()
    private val sourceRepository by inject<SourceRepository>()
    private val jsExtensionLoader by inject<JSExtensionLoader>()
    private val jsExtensionRepository by inject<JsExtensionRepository>()
    private val jsExtensionDiscovery by inject<ExtensionDiscovery>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupRepository.setup(lifecycleScope)

        // Nothing else asks for it, and creating it starts showing JS extensions as sources
        get<JsExtensionSourceBridge>()

        // First, because they have to listen before a phone can connect
        get<PhonePlayback>().follow(lifecycle)
        get<LinkTyping>()
        get<TvFront>().follow(lifecycle)
        get<SetupReceiver>()
        get<SetupPages>()
        get<TvAppearance>()
        get<LinkHost>().follow(lifecycle)

        // Its first use reads the key store
        lifecycleScope.launch(Dispatchers.Default) {
            get<SyncManager>().start()
            // Syncs when the internet comes back
            get<AccountWork>()
        }

        if (BuildConfig.SHOW_EXAMPLES) {
            lifecycleScope.launch(Dispatchers.Default) {
                setUpExampleSources(
                    sourceType = genericInfo.sourceType,
                    sourceRepository = sourceRepository,
                    currentService = dataStoreHandling.currentService,
                    onRegisterFailure = { Log.e("MainActivity", "Failed to load bundled JS extension", it) },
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

        // Android ends the app when it is allowed to install others, and the update goes on from its page
        if (get<WantedUpdate>().isWanted) openUpdate()

        // The intent of a restored activity was followed before
        if (savedInstanceState == null) follow(intent)

        setContent {
            TvRoot()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    /** From the notifications of the daily overview and of an update. */
    private fun follow(intent: Intent) {
        when (intent.data ?: return) {
            genericInfo.deepLinkDailyOverviewUri() ->
                get<SetupPages>().openOnTop { get<Navigation3Actions>().goToDailyOverview() }

            genericInfo.deepLinkAppUpdateUri(startDownload = false) -> openUpdate()

            // The page starts it, or asks for what is missing
            genericInfo.deepLinkAppUpdateUri(startDownload = true) -> {
                get<WantedUpdate>().isWanted = true
                openUpdate()
            }
        }
    }

    private fun openUpdate() = get<SetupPages>().openOnTop { get<Navigation3Actions>().goToAppUpdate() }
}
