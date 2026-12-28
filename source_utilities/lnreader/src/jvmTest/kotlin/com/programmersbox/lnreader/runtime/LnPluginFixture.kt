package com.programmersbox.lnreader.runtime

import org.junit.Assume.assumeTrue
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

/**
 * Real LNReader plugins, downloaded at test time from a pinned commit of `LNReader/lnreader-plugins` and never
 * committed here. Untrusted code: only run it in [LnPluginRuntime].
 *
 * Cached at `<lnreader.fixture.cache>/<sha256>.js` (the Gradle test task sets the property to
 * `<gradle user home>/caches/otaku-test-fixtures/lnreader`; fallback `build/test-fixtures`). A download whose
 * SHA-256 differs fails the test; one that cannot be fetched at all skips it.
 */
object LnPluginFixture {
    private const val BASE =
        "https://raw.githubusercontent.com/LNReader/lnreader-plugins/fc1190c49c6420e734e5101d02462dfe6d464278/.js/src/plugins/"
    private const val TIMEOUT_MS = 15_000

    /** Uses `htmlparser2`. */
    val royalRoad by plugin(
        "english/royalroad.js",
        "eb9b79422003a84229462d77349aa839455c7970dd0ff5162654e029f4fbf117",
    )

    /** Uses `cheerio` and `htmlparser2`. */
    val freeWebNovel by plugin(
        "english/FreeWebNovel%5Breadnovelfull%5D.js",
        "8ede8365b67c6d448a16172907c2fd610313ae195ae3e1d4fa0fb2ee2b78322b",
    )

    /** Uses `cheerio`, `dayjs`, `FormData` and chapter pages. */
    val lightNovelCave by plugin(
        "english/LightNovelCave%5Bwebnovelworld%5D.js",
        "05ba585aca07290d6af0f4cdeaded29ce540be5d4a37de62982fdd9759b196d4",
    )

    /** Reads its site and login from `@libs/storage`. */
    val komga by plugin(
        "multi/komga.js",
        "058e8151483fe6843b895656ccc91fbf1bec06ffecf0cdeab4067aedb6c8d2e9",
    )

    /** Reads the time zone from `Intl` when it loads. */
    val ranobeLib by plugin(
        "russian/ranobelib.js",
        "72272cf2c182f7ba78da1cbc9667e4034fcdc140f6b843723abfb869af64a8c0",
    )

    private val cacheDir get() = File(System.getProperty("lnreader.fixture.cache")?.takeIf { it.isNotBlank() } ?: "build/test-fixtures")

    private class HashMismatch(message: String) : AssertionError(message)

    /** The verified plugin code. Skips the calling test if it cannot be downloaded; fails on a hash mismatch. */
    private fun plugin(path: String, sha256: String): Lazy<String> = lazy {
        val file = runCatching { fetch(URI(BASE + path), sha256) }
            .onFailure { if (it is HashMismatch) throw it }
        assumeTrue("LNReader fixture unavailable: ${file.exceptionOrNull()}", file.isSuccess)
        file.getOrThrow().readText()
    }

    private fun fetch(uri: URI, sha256: String): File {
        val target = File(cacheDir, "$sha256.js")
        // Files only land here after verification (atomic move below), but re-check in case the cache was tampered with.
        if (target.isFile && sha256(target) == sha256) return target
        target.delete()

        target.parentFile.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.tmp")
        try {
            val connection = uri.toURL().openConnection() as HttpsURLConnection
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            check(connection.responseCode == 200) { "GET $uri -> ${connection.responseCode}" }
            connection.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            val actual = sha256(tmp)
            if (actual != sha256) throw HashMismatch("fixture from $uri has sha256 $actual, expected $sha256")
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            return target
        } finally {
            tmp.delete()
        }
    }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
}
