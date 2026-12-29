package com.programmersbox.lnreader.repo

import com.programmersbox.kmpmodels.KmpSources
import com.programmersbox.kmpmodels.RepoCheck
import com.programmersbox.lnreader.LnLanguages
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.writeFully
import io.ktor.utils.io.writer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val RAW = "https://raw.githubusercontent.com/LNReader/lnreader-plugins"
private const val V3 = "$RAW/plugins/v3.0.0/.dist/plugins.min.json"
private const val V4 = "$RAW/plugins/v4.0.0/.dist/plugins.min.json"
private const val OTHER = "https://example.com/p.json"
private const val GITHUB_RAW = "https://github.com/LNReader/lnreader-plugins/raw"

/** A commit that exists in a fork only. */
private const val FORK_COMMIT = "1bc758e1c3e999fa20e7d827d060310f02e83dd9"
private const val OFFICIAL_KEY = "github.com/lnreader/lnreader-plugins"

private fun entry(
    id: String,
    version: String = "1.0.0",
    url: String = "https://plugins.example/$id-$version.js",
    lang: String = "English",
) = """{"id":"$id","name":"Name $id","site":"https://$id.example/","lang":"$lang","version":"$version","url":"$url",
    "iconUrl":"https://icons.example/$id.png","customCSS":"https://plugins.example/x.css"}"""

class LnRepoClientTest {
    /** Links that are not in [pages] answer with 404. */
    private fun client(vararg pages: Pair<String, String>) = LnRepoClient(
        HttpClient(MockEngine { request ->
            pages.toMap()[request.url.toString()]?.let { respond(it) } ?: respondError(HttpStatusCode.NotFound)
        }),
    )

    @Test
    fun everyVersionOfAGithubRepoHasOneKey() {
        listOf(
            V3,
            V4,
            "  $V3\n",
            "$V3?a=b#c",
            "HTTPS://RAW.GitHubUserContent.com/lnreader/LNReader-Plugins/master/p.json",
            "$RAW/refs/heads/master/p.json",
            "$RAW/refs/tags/v1/p.json",
            "$RAW/heads/master/p.json",
            "$RAW/HEAD/p.json",
            "$RAW/feature/new-games-1.0_x/p.json",
            "https://github.com/LNReader/lnreader-plugins/raw/master/p.json",
            "https://github.com/LNReader/lnreader-plugins/raw/refs/heads/plugins/v3.0.0/.dist/plugins.min.json",
        ).forEach { assertEquals(OFFICIAL_KEY, lnRepoKey(it), it) }
    }

    @Test
    fun anythingDoubtfulKeepsTheFullLink() {
        listOf(
            OTHER,
            "http://raw.githubusercontent.com/LNReader/lnreader-plugins/master/p.json",
            "https://raw.githubusercontent.com.evil.com/LNReader/lnreader-plugins/x.json",
            "https://evil.com/raw.githubusercontent.com/LNReader/lnreader-plugins/x.json",
            "https://user@raw.githubusercontent.com/LNReader/lnreader-plugins/master/x.json",
            "https://raw.githubusercontent.com@evil.com/LNReader/lnreader-plugins/master/x.json",
            "https://raw.githubusercontent.com:8443/LNReader/lnreader-plugins/master/x.json",
            "https://raw.githubusercontent.com./LNReader/lnreader-plugins/master/x.json",
            "https://evil.com\\@raw.githubusercontent.com/LNReader/lnreader-plugins/master/x.json",
            "https://raw.githubusercontent.com\\LNReader/lnreader-plugins/master/x.json",
            "https://raw.githubu\u017Fercontent.com/LNReader/lnreader-plugins/master/x.json",
            "https://raw.githubusercontent.com//LNReader/lnreader-plugins/master/x.json",
            "https://raw.githubusercontent.com/LNReader/lnreader-plugins",
            // These lead to another repo.
            "https://raw.githubusercontent.com/LNReader/lnreader-plugins/../../evil/repo/master/x.json",
            "https://raw.githubusercontent.com/LNReader/lnreader-plugins/%2e%2e/%2E%2E/evil/repo/master/x.json",
            "https://raw.githubusercontent.com/LNReader/../evil/repo/master/x.json",
            "https://raw.githubusercontent.com/LNReader/%2e%2e/evil/repo/master/x.json",
            "https://raw.githubusercontent.com/LNReader%2flnreader-plugins/repo/master/x.json",
            "https://raw.githubusercontent.com/LNReader/lnreader-plugins/..\\..\\evil/repo/master/x.json",
            // Anyone can put files at these GitHub links.
            "$RAW/refs/pull/3083/head/x.json",
            "$RAW/pull/3083/head/x.json",
            "$RAW/refs%2Fpull%2F3083%2Fhead/x.json",
            "$RAW/PULL/3083/head/x.json",
            "$RAW/pulls/3083/head/x.json",
            "$RAW/refs/heads/pull/3083/head/x.json",
            "$RAW/$FORK_COMMIT/x.json",
            "$RAW/${FORK_COMMIT.uppercase()}/x.json",
            "$RAW/1bc7/x.json",
            "$RAW/1bc758e~1/x.json",
            "$RAW/refs/1bc758e/x.json",
            "$RAW/refs/heads/1bc758e/x.json",
            "$RAW/refs/tags/1bc758e/x.json",
            "$RAW/heads/1bc758e/x.json",
            "$RAW/refs/heads/heads/1bc758e/x.json",
            "$RAW/foo/$FORK_COMMIT/x.json",
            "$RAW/foo/${"ab".repeat(32)}/x.json",
            // What `git describe` prints. Only the hash counts.
            "$RAW/x-1-g$FORK_COMMIT/x.json",
            "$RAW/x-1-g1bc7/x.json",
            "$RAW/x-1-G1BC7/x.json",
            "$RAW/refs/heads/x-1-g$FORK_COMMIT/x.json",
            "$RAW/refs/tags/x-1-g$FORK_COMMIT/x.json",
            "$RAW/heads/x-1-g1bc7/x.json",
            "$RAW/foo/x-1-g$FORK_COMMIT/x.json",
            "$GITHUB_RAW/x-1-g$FORK_COMMIT/x.json",
            // What GitHub fetched last.
            "$RAW/FETCH_HEAD/x.json",
            "$GITHUB_RAW/refs/heads/FETCH_HEAD/x.json",
            "$RAW/master^2/x.json",
            "$RAW/master@{1}/x.json",
            "$RAW/:/x.json",
            "$RAW/refs/notes/commits/x.json",
            "$RAW/master",
            "$RAW/refs/heads/master",
            "https://raw.githubusercontent.com",
            "https://raw.githubusercontent.com/",
            "https://raw.githubusercontent.com/LNReader",
            "https://github.com",
            "https://github.com/LNReader/lnreader-plugins/raw",
            "https://",
            "",
            "$GITHUB_RAW/refs/pull/3083/head/x.json",
            "$GITHUB_RAW/$FORK_COMMIT/x.json",
            "https://github.com/LNReader/lnreader-plugins/files/123/x.json",
            "https://github.com/user-attachments/files/123/x.json",
        ).forEach { assertEquals(it, lnRepoKey(it)) }
    }

    @Test
    fun packageNameDependsOnTheRepo() {
        // printf 'github.com/lnreader/lnreader-plugins' | shasum -a 256
        assertEquals("lnreader.e2a0896e.royalroad", lnPackageName(OFFICIAL_KEY, "royalroad"))
        assertTrue(lnPackageName(OTHER, "royalroad") != lnPackageName(OFFICIAL_KEY, "royalroad"))
    }

    @Test
    fun onlyWebIconsAreKept() = runTest {
        suspend fun icon(url: String) =
            client(V3 to "[${entry("a").replace("https://icons.example/a.png", url)}]").fetch(listOf(V3)).single().iconUrl
        assertEquals("http://icons.example/a.png", icon("http://icons.example/a.png"))
        listOf("file:///etc/passwd", "content://media/1", "data:image/png;base64,AA", "a.png", "").forEach { assertEquals("", icon(it), it) }
    }

    @Test
    fun checkFindsPlugins() = runTest {
        val found = assertIs<RepoCheck.Found>(client(V3 to "[${entry("a")}]").check(" $V3 "))
        assertEquals("LNReader/lnreader-plugins", found.name)
        val remote = found.remotes.single()
        assertEquals("Name a", remote.name)
        assertEquals(lnPackageName(OFFICIAL_KEY, "a"), remote.packageName)
        assertEquals("1.0.0", remote.version)
        assertEquals("https://plugins.example/a-1.0.0.js", remote.downloadLink)
        assertEquals("https://icons.example/a.png", remote.iconUrl)
        assertEquals("en", remote.lang)
        assertEquals(listOf(KmpSources("Name a", "https://a.example/", "1.0.0")), remote.sources)
    }

    @Test
    fun checkNamesOtherReposByHost() = runTest {
        val pull = "$RAW/pull/3083/head/x.json"
        val client = client(OTHER to "[${entry("a")}]", pull to "[${entry("a")}]")
        assertEquals("example.com", assertIs<RepoCheck.Found>(client.check(OTHER)).name)
        assertEquals("raw.githubusercontent.com", assertIs<RepoCheck.Found>(client.check(pull)).name)
    }

    @Test
    fun checkRefusesOtherFormats() = runTest {
        listOf(
            """{"id":"a","site":"b","version":"c","url":"d"}""",
            """[{"id":"a","version":"1","url":"https://x.example/a.js"}]""",
            """[{"name":"x","pkg":"y"}]""",
            "[]",
            "[1]",
        ).forEach { assertEquals(RepoCheck.NotThisFormat, client(OTHER to it).check(OTHER), it) }
    }

    @Test
    fun checkReportsFailures() = runTest {
        assertIs<RepoCheck.Failed>(client().check("http://example.com/p.json"))
        assertIs<RepoCheck.Failed>(client().check(OTHER))
        assertIs<RepoCheck.Failed>(client(OTHER to "<!DOCTYPE html>").check(OTHER))
    }

    @Test
    fun checkSurvivesDeepNesting() = runTest {
        val depth = 1_000_000
        listOf(
            "[".repeat(depth),
            "[".repeat(depth) + "]".repeat(depth),
            "[{\"a\":".repeat(depth) + "1" + "}]".repeat(depth),
            """[{"id":"a","site":"b","version":"c","url":""" + "[".repeat(depth) + "]".repeat(depth) + "}]",
        ).forEach { client(OTHER to it).check(OTHER) }
    }

    @Test
    fun checkStopsReadingAnEndlessIndex() = runTest {
        val scope = CoroutineScope(Dispatchers.Default + Job())
        fun endless(): ByteReadChannel = scope.writer {
            val spaces = ByteArray(8192) { ' '.code.toByte() }
            while (true) channel.writeFully(spaces)
        }.channel
        val result = LnRepoClient(HttpClient(MockEngine { respond(endless()) })).check(OTHER)
        scope.cancel()
        assertTrue("too large" in assertIs<RepoCheck.Failed>(result).message)
    }

    @Test
    fun checkDoesNotChangeTheLookup() = runTest {
        val client = client(OTHER to "[${entry("a")}]")
        client.check(OTHER)
        assertNull(client.pluginFor("https://plugins.example/a-1.0.0.js"))
    }

    @Test
    fun fetchSkipsFailingRepos() = runTest {
        val client = client(OTHER to "[${entry("a")}]", V3 to "{}")
        val remotes = client.fetch(
            listOf("https://bad.example/p.json", "https://raw.githubusercontent.com/LNReader", "http://example.com/p.json", V3, "", OTHER, " $OTHER"),
        )
        assertEquals(listOf("Name a"), remotes.map { it.name })
        val (key, plugin) = assertNotNull(client.pluginFor(remotes.single().downloadLink))
        assertEquals(OTHER, key)
        assertEquals("a", plugin.id)
        assertEquals("https://a.example/", plugin.site)
    }

    @Test
    fun fetchDropsUnsafeAndMalformedEntries() = runTest {
        val entries = listOf(
            entry("insecure", url = "http://plugins.example/a.js"),
            entry("file", url = "file:///a.js"),
            entry("../evil"),
            entry("a/b"),
            entry(".."),
            entry(".hidden"),
            entry(""),
            entry("sp ace"),
            """{"id":{},"name":"x","site":"x","lang":"x","version":"1","url":"https://x.example/a.js"}""",
            """{"id":"noName","site":"x","version":"1","url":"https://x.example/a.js"}""",
            "7",
            entry("Good.one_1-2"),
        )
        val remotes = client(OTHER to entries.joinToString(",", "[", "]")).fetch(listOf(OTHER))
        assertEquals(listOf("Name Good.one_1-2"), remotes.map { it.name })
    }

    @Test
    fun fetchKeepsTheNewestVersionInOneRepo() = runTest {
        val client = client(
            V3 to "[${entry("a", "1.9.0")},${entry("b", "3.0.0")}]",
            V4 to "[${entry("a", "1.10.0")},${entry("b", "2.0.0")}]",
            OTHER to "[${entry("a", "9.0.0")}]",
        )
        val remotes = client.fetch(listOf(V3, V4, OTHER))
        assertEquals(listOf("1.10.0", "3.0.0", "9.0.0"), remotes.map { it.version })
        assertEquals(3, remotes.map { it.packageName }.distinct().size)
        assertEquals(OFFICIAL_KEY, client.pluginFor("https://plugins.example/a-1.10.0.js")?.first)
        assertNull(client.pluginFor("https://plugins.example/a-1.9.0.js"))
    }

    @Test
    fun fetchListsADownloadLinkOnce() = runTest {
        val url = "https://plugins.example/same.js"
        val index = "[${entry("a", url = url)},${entry("b", url = url)}]"
        val client = client(V3 to index, OTHER to index)
        assertEquals(listOf("Name a"), client.fetch(listOf(V3, OTHER)).map { it.name })
        assertEquals(OFFICIAL_KEY to "a", client.pluginFor(url)?.let { (key, plugin) -> key to plugin.id })
    }

    @Test
    fun languageNamesBecomeCodes() = runTest {
        val names = mapOf(
            "\u200Eالعربية" to "ar", "বাংলা" to "bn", "中文, 汉语, 漢語" to "zh", "English" to "en", "Français" to "fr",
            "Bahasa Indonesia" to "id", "日本語" to "ja", "조선말, 한국어" to "ko", "Polski" to "pl", "Português" to "pt",
            "Русский" to "ru", "Español" to "es", "ไทย" to "th", "Türkçe" to "tr", "Українська" to "uk", "Tiếng Việt" to "vi",
            "Multi" to "all",
        )
        names.forEach { (name, code) -> assertEquals(code, LnLanguages.codeFor(name), name) }
        assertEquals("ar", LnLanguages.codeFor("العربية"))
        assertNull(LnLanguages.codeFor("Klingon"))
        val remotes = client(OTHER to "[${entry("a", lang = "Klingon")}]").fetch(listOf(OTHER))
        assertEquals("", remotes.single().lang)
    }
}
