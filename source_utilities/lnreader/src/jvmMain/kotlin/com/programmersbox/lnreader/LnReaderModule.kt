package com.programmersbox.lnreader

import ca.gosyer.appdirs.AppDirs
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.lnreader.repo.LnRepoClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.OkHttpClient
import org.koin.dsl.binds
import org.koin.dsl.module
import java.io.File
import kotlin.time.Duration.Companion.seconds

val lnReaderModule = module {
    single { LnRepoClient(HttpClient(OkHttp) { engine { config { followSslRedirects(false) } } }) }
    single {
        LnPluginStore(
            root = File(get<AppDirs>().getUserDataDir(), "lnreader-plugins"),
            // Plugin files are executed; do not follow an https -> http redirect.
            client = OkHttpClient.Builder().followSslRedirects(false).build(),
        )
    }
    single {
        LnReaderCatalog(
            settings = get(),
            repoClient = get(),
            store = get(),
            cacheRoot = File(get<AppDirs>().getUserCacheDir(), "lnreader-chapters"),
            // Many novel sites are slow.
            client = OkHttpClient.Builder()
                .connectTimeout(30.seconds)
                .readTimeout(30.seconds)
                .build(),
            // The loader needs the catalogs first, so it is looked up when it is used.
            reloadSources = { get<SourceLoader>().blockingLoad() },
        )
    } binds arrayOf(KmpExternalCustomApiServicesCatalog::class, LnSettingsAccess::class)
}
