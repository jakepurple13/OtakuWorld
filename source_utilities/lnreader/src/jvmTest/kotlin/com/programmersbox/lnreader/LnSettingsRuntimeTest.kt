package com.programmersbox.lnreader

import com.programmersbox.lnreader.repo.LnPluginEntry
import com.programmersbox.lnreader.repo.LnRepoClient
import com.programmersbox.lnreader.runtime.LnPluginRuntime
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Settings and first installs with the real runtime. */
class LnSettingsRuntimeTest {
    private val server = MockWebServer()
    private val root = Files.createTempDirectory("lnsettings").toFile()

    @AfterTest
    fun tearDown() {
        server.close()
        root.deleteRecursively()
    }

    @Test
    fun `a plugin reads and keeps its values`() = runBlocking {
        server.start()
        server.enqueue(MockResponse.Builder().body(PLUGIN).build())
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
            chain.proceed(chain.request().newBuilder().url(url).build()).newBuilder().request(chain.request()).build()
        }.build()
        val entry = LnPluginEntry("foo", "Foo", "https://foo.test", "English", "1.0.0", "https://a.test/foo.js")
        val index = """[{"id":"foo","name":"Foo","site":"https://foo.test","lang":"English","version":"1.0.0","url":"${entry.url}"}]"""
        val catalog = LnReaderCatalog(
            repoClient = LnRepoClient(HttpClient(MockEngine { respond(index) })),
            store = LnPluginStore(File(root, "plugins"), client),
            cacheRoot = File(root, "cache"),
            trustedRepos = { setOf(REPO) },
            addTrustedRepo = {},
            reloadSources = {},
            newRuntime = { plugin, code, storage ->
                LnPluginRuntime(plugin.entry.id, code, fetcher = { error("No network") }, storage = storage)
            },
        )
        catalog.install(catalog.getRemoteSources(listOf(REPO)).single())
        val service = catalog.getSources().single().apiService
        // The value that the plugin saves on the first call is there on the second, and after a restart of the plugin.
        assertEquals(listOf("none/first"), service.recent(1).map { it.title })
        assertEquals(listOf("none/again"), service.recent(1).map { it.title })
        catalog.save("lnreader:foo", "url", JsonPrimitive("mine"))
        assertEquals(listOf("mine/again"), service.recent(1).map { it.title })
    }

    private companion object {
        const val REPO = "https://a.test/plugins.json"
        const val PLUGIN = """
            var storage = require('@libs/storage').storage;
            exports.default = {
                id: 'foo', name: 'Foo', site: 'https://foo.test', version: '1.0.0',
                pluginSettings: { url: { value: '', label: 'Url' } },
                popularNovels: function () {
                    var name = (storage.get('url') || 'none') + '/' + (storage.get('seen') ? 'again' : 'first');
                    storage.set('seen', true);
                    return Promise.resolve([{ name: name, path: 'p' }]);
                },
            };
        """
    }
}
