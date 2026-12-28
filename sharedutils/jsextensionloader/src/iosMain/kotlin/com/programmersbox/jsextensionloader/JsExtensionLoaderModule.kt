package com.programmersbox.jsextensionloader

import com.programmersbox.datastore.IosPaths
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import org.koin.core.module.Module
import org.koin.dsl.module

private val jsExtensionLoaderHttpJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

/**
 * The system waits a minute for a server that says nothing, which leaves Browse loading for as long.
 * [silenceTimeoutSeconds] starts over whenever data arrives, so slow downloads still finish.
 */
internal fun extensionHttpClient(silenceTimeoutSeconds: Double = 15.0) = HttpClient(Darwin) {
    engine { configureSession { timeoutIntervalForRequest = silenceTimeoutSeconds } }
    install(ContentNegotiation) { json(jsExtensionLoaderHttpJson) }
}

val jsExtensionLoaderModule: Module = module {
    single { extensionHttpClient() }
    single<HostBridge> { KtorHostBridge(get()) }
    single { JSExtensionLoader(get()) }
    single { JsExtensionRepository() }
    single { JsExtensionImporter(get(), get(), get()) }
    single { ExtensionUpdateChecker(get()) }
    single { JsExtensionUpdateSettings() }
    single {
        ExtensionDiscovery(
            extensionsDirectoryPath = IosPaths.documents() + "/js_extensions",
            bundledResourcesSubdirectory = "js_extensions",
            client = get(),
        )
    }
}
