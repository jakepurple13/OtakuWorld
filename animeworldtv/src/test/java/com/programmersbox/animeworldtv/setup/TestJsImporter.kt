package com.programmersbox.animeworldtv.setup

import android.content.Context
import com.programmersbox.jsextensionloader.ExtensionDiscovery
import com.programmersbox.jsextensionloader.HostBridge
import com.programmersbox.jsextensionloader.JSExtensionLoader
import com.programmersbox.jsextensionloader.JsExtensionImporter
import com.programmersbox.jsextensionloader.JsExtensionRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine

/** For the view model of the extensions, which needs one. The TV has no page to import scripts. */
internal fun testJsImporter(context: Context) = JsExtensionImporter(
    discovery = ExtensionDiscovery(context, "js_extensions", HttpClient(MockEngine { error("unused") })),
    loader = JSExtensionLoader(object : HostBridge {
        override suspend fun httpGet(url: String, headersJson: String) = error("unused")
    }),
    repository = JsExtensionRepository(),
)
