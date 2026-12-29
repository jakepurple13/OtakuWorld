package com.programmersbox.jsextensionloader

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfFile
import platform.posix.getenv
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private object StubHostBridge : HostBridge {
    override suspend fun httpGet(url: String, headersJson: String): String = ""
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class ExampleScriptsIosTest {

    private fun moduleFile(path: String): String {
        val directory = requireNotNull(getenv("JS_EXTENSION_MODULE_DIR")) { "Run through Gradle" }.toKString()
        return requireNotNull(NSString.stringWithContentsOfFile("$directory/$path", NSUTF8StringEncoding, null))
    }

    private fun assertEveryCallReturnsSomething(path: String) = runBlocking {
        val extension = JSExtensionLoader(StubHostBridge)
            .load(moduleFile(path), path.substringAfterLast('/'), null)
        try {
            assertTrue(extension.getPopular(1).isNotEmpty())
            assertTrue(extension.getLatest(1).isNotEmpty())
            val found = extension.search("item", 1)
            assertTrue(found.isNotEmpty())
            val detail = extension.getDetail(found.first().url)
            assertTrue(detail.chapters.isNotEmpty())
            assertTrue(extension.getContent(detail.chapters.first().url).urls.isNotEmpty())
        } finally {
            extension.close()
            extension.awaitClosed()
        }
    }

    @Test
    fun mangaExample() {
        assertEveryCallReturnsSomething("src/androidMain/res/raw/example_manga.js")
    }

    @Test
    fun animeExample() {
        assertEveryCallReturnsSomething("src/androidMain/res/raw/example_anime.js")
    }

    @Test
    fun novelExample() {
        assertEveryCallReturnsSomething("src/androidMain/res/raw/example_novel.js")
    }

    @Test
    fun typeScriptSample() {
        assertEveryCallReturnsSomething("samples/sample-extension.ts")
    }

    @Test
    fun callingAnUnloadedExtensionSaysSo() = runBlocking {
        val extension = JSExtensionLoader(StubHostBridge)
            .load(moduleFile("samples/sample-extension.js"), "sample-extension.js", null)
        extension.close()
        extension.awaitClosed()

        val failure = assertFailsWith<IllegalStateException> { extension.getPopular(1) }

        assertEquals("sample-extension was unloaded", failure.message)
    }

    @Test
    fun importedScriptSurvivesARestartAndAnUnreadableOneIsAFailure() = runBlocking {
        val directory = NSTemporaryDirectory() + NSUUID().UUIDString + "/js_extensions"
        val fileManager = NSFileManager.defaultManager
        fun importer(repository: JsExtensionRepository) = JsExtensionImporter(
            ExtensionDiscovery(directory, "js_extensions", HttpClient(Darwin)),
            JSExtensionLoader(StubHostBridge),
            repository,
        )
        val first = JsExtensionRepository()
        val second = JsExtensionRepository()
        try {
            val script = moduleFile("samples/sample-extension.js")
            val manifest = """{"id":"chosen","name":"From manifest","version":"2.0.0"}"""
            val result = importer(first).checkFile("sample.js", script, manifest)
            importer(first).install((result as JsImportResult.Ready).pending)
            // 0xFF is never valid UTF-8.
            val invalidUtf8 = NSData.create(base64EncodedString = "/w==", options = 0u)
            fileManager.createFileAtPath("$directory/binary.js", invalidUtf8, null)

            val restarted = importer(second)
            restarted.loadInstalled()

            assertEquals(listOf("chosen"), second.extensions.value.map { it.manifest.id })
            assertContains(restarted.failures.value.single().message, "UTF-8")
            assertEquals("binary.js", restarted.failures.value.single().fileName)

            assertTrue(restarted.remove("chosen"))
            assertEquals(listOf("binary.js"), fileManager.contentsOfDirectoryAtPath(directory, null))
        } finally {
            (first.extensions.value + second.extensions.value).forEach { it.close() }
            fileManager.removeItemAtPath(directory, null)
        }
    }
}
