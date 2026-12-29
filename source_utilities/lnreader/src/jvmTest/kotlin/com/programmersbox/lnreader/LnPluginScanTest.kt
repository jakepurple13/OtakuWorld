package com.programmersbox.lnreader

import com.programmersbox.lnreader.repo.LnPluginEntry
import com.programmersbox.lnreader.repo.LnRepoClient
import com.programmersbox.lnreader.repo.lnRepoKey
import com.programmersbox.lnreader.runtime.LnFetcher
import com.programmersbox.lnreader.runtime.LnPluginFixture
import com.programmersbox.lnreader.runtime.LnPluginInfo
import com.programmersbox.lnreader.runtime.LnPluginRuntime
import com.programmersbox.lnreader.runtime.MapStorage
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Developer tool that installs every plugin of the official index at the commit that [LnPluginFixture] uses too, and
 * reports the ones that do not load. Skipped unless asked for:
 *
 * `./gradlew :source_utilities:lnreader:jvmTest --tests '*LnPluginScanTest*' -Plnreader.scan=true --info`
 *
 * It loads each plugin and reads its info, but calls nothing else, and every request a plugin makes is refused, so no
 * novel site is contacted. The report goes to the test output, which `--info` shows. Fails when the plugins that do not
 * load, and their errors, are not exactly [UNSUPPORTED].
 *
 * Downloaded plugins are untrusted code: they only run in [LnPluginRuntime] and are deleted at the end.
 */
class LnPluginScanTest {
    private class Result(val id: String, val info: LnPluginInfo?, val error: String?, val notes: List<String>)

    @Test
    fun scanOfficialPlugins() = runBlocking {
        assumeTrue("add -Plnreader.scan=true to run", System.getProperty("lnreader.scan") == "true")
        val root = Files.createTempDirectory("lnreader-scan").toFile()
        val http = HttpClient(OkHttp)
        try {
            val client = LnRepoClient(http)
            val remotes = client.fetch(listOf("$BASE/.dist/plugins.min.json"))
            val entries = remotes.map { checkNotNull(client.pluginFor(it.downloadLink)).second }
                // The index links to a tag, which can move.
                .map { it.copy(url = it.url.replace("$REPO/plugins/v3.0.0/", "$BASE/")) }
            assertEquals(emptyList(), entries.map { it.url }.filterNot { it.startsWith("$BASE/") }, "not at the pinned commit")
            val store = LnPluginStore(root, OkHttpClient())
            val parallel = Semaphore(8)
            val results = entries.map { entry ->
                async { parallel.withPermit { scan(store, entry) } }
            }.awaitAll().sortedBy { it.id }

            val failed = results.filter { it.error != null }
            println("LNReader scan: ${results.size} plugins, ${results.size - failed.size} loaded, ${failed.size} failed")
            failed.groupBy { it.error }.forEach { (error, group) -> println("FAILED $error: ${group.joinToString { it.id }}") }
            results.flatMap { result -> result.notes.map { it to result.id } }.groupBy({ it.first }, { it.second })
                .toSortedMap().forEach { (note, ids) -> println("NOTE $note: ${ids.size}: ${ids.joinToString()}") }

            assertEquals(PLUGINS, results.size)
            assertEquals(UNSUPPORTED, failed.associate { it.id to it.error })
        } finally {
            http.close()
            root.deleteRecursively()
        }
    }

    private suspend fun scan(store: LnPluginStore, entry: LnPluginEntry): Result {
        val requests = ConcurrentLinkedQueue<String>()
        val fetcher = LnFetcher { request ->
            requests += request.url
            error("The scan refuses requests")
        }
        val installed = store.install(lnRepoKey(BASE), entry) { code ->
            val runtime = LnPluginRuntime(entry.id, code, fetcher, MapStorage())
            try {
                runtime.info()
            } finally {
                runtime.close()
            }
        }
        val info = installed.info
        val modules = REQUIRE.findAll(store.code(installed)).map { it.groupValues[1] }.toSet()
        val notes = buildList {
            if (requests.isNotEmpty()) add("asks for the network while loading")
            if (LnLanguages.codeFor(entry.lang) == null) add("unknown language ${entry.lang}")
            missingModules(modules).forEach { add("missing module $it") }
            if (info != null) {
                if (info.id != entry.id) add("id differs from the index")
                if (info.version != entry.version) add("version differs from the index")
                if (parsePluginSettings(info.settings).size != info.settings.size) add("unknown setting type")
            }
        }
        return Result(entry.id, info, installed.loadError, notes)
    }

    /** `require` gives nothing for an unknown module, so a plugin that needs one only fails when it uses it. */
    private suspend fun missingModules(names: Set<String>): List<String> {
        val list = names.joinToString(prefix = "[", postfix = "]") { "'$it'" }
        val code = "exports.default = { id: 'probe', site: $list.filter(function (name) { return !require(name); }).join(' ') };"
        val runtime = LnPluginRuntime("probe", code, { error("No network") }, MapStorage())
        try {
            return runtime.info().site.split(' ').filter { it.isNotEmpty() }
        } finally {
            runtime.close()
        }
    }

    private companion object {
        const val REPO = "https://raw.githubusercontent.com/LNReader/lnreader-plugins"
        const val BASE = "$REPO/fc1190c49c6420e734e5101d02462dfe6d464278"

        /** Plugins in the index at that commit. */
        const val PLUGINS = 393

        /** Needs `BigInt`, which this QuickJs does not have. */
        val UNSUPPORTED = mapOf("mvlempyr.com" to "invalid number literal")

        val REQUIRE = Regex("""\brequire\(["']([^"']+)["']\)""")
    }
}
