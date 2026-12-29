package com.programmersbox.jsextensionloader

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import java.io.File
import java.net.URLClassLoader
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JsExtensionImporterTest {

    private object NoOpHostBridge : HostBridge {
        override suspend fun httpGet(url: String, headersJson: String): String = ""
    }

    private val dir = kotlin.io.path.createTempDirectory().toFile()
    private val classes = kotlin.io.path.createTempDirectory().toFile()
    private val repositories = mutableListOf<JsExtensionRepository>()

    private var status = HttpStatusCode.OK
    private var body = ""

    private class App(val repository: JsExtensionRepository, val importer: JsExtensionImporter) {
        fun registered() = repository.extensions.value.map { it.manifest.id }.sorted()
    }

    /** A new [App] over the same folder stands for the app after a restart. */
    private fun app(): App {
        val discovery = ExtensionDiscovery(
            extensionsDir = { dir },
            bundledResourcesDir = "js_extensions",
            client = HttpClient(MockEngine { respond(body, status) }),
            classLoader = URLClassLoader(arrayOf(classes.toURI().toURL()), null),
        )
        val repository = JsExtensionRepository().also(repositories::add)
        return App(repository, JsExtensionImporter(discovery, JSExtensionLoader(NoOpHostBridge), repository))
    }

    @AfterTest
    fun tearDown() {
        repositories.forEach { repository -> repository.extensions.value.forEach { repository.unload(it.manifest.id) } }
        dir.deleteRecursively()
        classes.deleteRecursively()
    }

    private fun script(name: String = "Sample", version: String = "1.0.0") =
        SampleExtensionFixture.SCRIPT_TEXT
            .replace("// name: Sample Extension", "// name: $name")
            .replace("// version: 1.0.0", "// version: $version")

    private fun manifest(id: String, version: String = "1.0.0") =
        """{"id":"$id","name":"From manifest","version":"$version"}"""

    private fun files() = dir.list().orEmpty().sorted()

    private fun bundle(fileName: String, text: String) {
        File(classes, "js_extensions").apply { mkdirs() }.resolve(fileName).writeText(text)
    }

    private suspend fun JsExtensionImporter.ready(
        fileName: String,
        text: String = script(),
        manifestJson: String? = null,
    ): PendingJsImport = when (val result = checkFile(fileName, text, manifestJson)) {
        is JsImportResult.Ready -> result.pending
        is JsImportResult.Invalid -> error(result.message)
    }

    private fun JsImportResult.message() = (this as JsImportResult.Invalid).message

    @Test
    fun installedScriptLoadsAfterRestart() = runTest {
        val first = app()
        first.importer.install(first.importer.ready("My Source.js"))
        assertEquals(listOf("MySource"), first.registered())
        assertEquals(setOf("MySource"), first.importer.importedIds.value)

        val second = app()
        second.importer.loadInstalled()

        assertEquals(listOf("MySource"), second.registered())
        assertEquals(setOf("MySource"), second.importer.importedIds.value)
    }

    @Test
    fun checkSavesAndRegistersNothing() = runTest {
        val app = app()
        body = script()

        app.importer.ready("a.js")
        assertTrue(app.importer.checkUrl("https://example.com/b.js") is JsImportResult.Ready)

        assertEquals(emptyList(), files())
        assertEquals(emptyList(), app.registered())
    }

    @Test
    fun missingFunctionsAreNamed() = runTest {
        val text = "// name: Half\n// version: 1.0.0\n" + SampleExtensionFixture.MISSING_FUNCTIONS_SCRIPT

        assertContains(app().importer.checkFile("half.js", text, null).message(), "getContentParse")
    }

    @Test
    fun missingNameOrVersionIsInvalid() = runTest {
        val importer = app().importer
        val expected = "The script needs a name and a version"

        assertEquals(expected, importer.checkFile("a.js", "// version: 1.0.0\n", null).message())
        assertEquals(expected, importer.checkFile("a.js", "// name: A\n", null).message())
        assertEquals(expected, importer.checkFile("a.js", script(), """{"name":"A"}""").message())
    }

    @Test
    fun otherFileTypesAreInvalid() = runTest {
        val importer = app().importer

        assertEquals("Only .js and .ts files can be imported", importer.checkFile("a.txt", script(), null).message())
    }

    @Test
    fun httpErrorIsInvalidAndSavesNothing() = runTest {
        val app = app()
        status = HttpStatusCode.NotFound
        body = script()

        val result = app.importer.checkUrl("https://example.com/a.js")

        assertEquals("The server answered 404", result.message())
        assertEquals(emptyList(), files())
    }

    @Test
    fun htmlPageIsInvalid() = runTest {
        body = "<html>"

        assertTrue(app().importer.checkUrl("https://example.com/a.js") is JsImportResult.Invalid)
    }

    @Test
    fun urlImportIsSavedUnderTheCleanedName() = runTest {
        val app = app()
        body = script()

        val result = app.importer.checkUrl("https://example.com/dir/My%20Source.TS?token=1#top")
        app.importer.install((result as JsImportResult.Ready).pending)

        assertEquals(listOf("MySource.ts"), files())
        assertEquals(listOf("MySource"), app.registered())
    }

    @Test
    fun unsafeNamesStayInsideTheFolder() {
        assertEquals("a.js", safeExtensionFileName("../../a.js"))
        assertEquals("b.js", safeExtensionFileName("x%2F..%2Fb.js?t=1#z"))
        assertNull(safeExtensionFileName(".."))
        assertNull(safeExtensionFileName("/"))
        assertNull(safeExtensionFileName(".hidden.js"))
    }

    @Test
    fun oneBrokenScriptDoesNotStopTheRest() = runTest {
        File(dir, "good.js").writeText(script())
        File(dir, "broken.js").writeText("// name: Broken\n// version: 1.0.0\nfunction (")
        File(dir, "good2.ts").writeText(script())
        File(dir, "folder.js").mkdirs()
        val app = app()

        app.importer.loadInstalled()

        assertEquals(listOf("good", "good2"), app.registered())
        assertEquals(listOf("broken.js", "folder.js"), app.importer.failures.value.map { it.fileName }.sorted())
    }

    @Test
    fun duplicateIdsOnDiskKeepTheFirstFileAndAreRemovedTogether() = runTest {
        File(dir, "b.js").writeText(script())
        File(dir, "b.manifest.json").writeText(manifest("same", "2.0.0"))
        File(dir, "a.js").writeText(script())
        File(dir, "a.manifest.json").writeText(manifest("same", "1.0.0"))
        val app = app()

        app.importer.loadInstalled()
        assertEquals("1.0.0", app.repository.extensions.value.single().manifest.version)

        assertTrue(app.importer.remove("same"))
        assertEquals(emptyList(), files())
    }

    @Test
    fun replacingUnderANewNameRemovesTheOldFile() = runTest {
        val app = app()
        app.importer.install(app.importer.ready("old.js", manifestJson = manifest("same", "1.0.0")))

        app.importer.install(app.importer.ready("new.js", manifestJson = manifest("same", "2.0.0")))

        assertEquals(listOf("new.js", "new.manifest.json"), files())
        assertEquals("2.0.0", app.repository.extensions.value.single().manifest.version)
    }

    @Test
    fun replacingWithTheOtherLanguageKeepsTheNewManifest() = runTest {
        val app = app()
        app.importer.install(app.importer.ready("a.js", manifestJson = manifest("same", "1.0.0")))

        app.importer.install(app.importer.ready("a.ts", manifestJson = manifest("same", "2.0.0")))

        assertEquals(listOf("a.manifest.json", "a.ts"), files())
    }

    @Test
    fun aNameThatOnlyDiffersInCaseDoesNotDeleteTheNewFile() = runTest {
        val app = app()
        app.importer.install(app.importer.ready("source.js", manifestJson = manifest("same", "1.0.0")))

        app.importer.install(app.importer.ready("Source.js", manifestJson = manifest("same", "2.0.0")))

        assertEquals(listOf("Source.js", "Source.manifest.json"), files())
    }

    @Test
    fun aScriptWithoutAManifestDoesNotInheritTheOldOne() = runTest {
        val app = app()
        app.importer.install(app.importer.ready("a.js", manifestJson = manifest("other")))

        val pending = app.importer.ready("a.js")
        assertEquals(listOf("other"), pending.replaces.map { it.id })
        app.importer.install(pending)

        assertEquals(listOf("a.js"), files())
        assertEquals(listOf("a"), app.registered())
        assertEquals(setOf("a"), app.importer.importedIds.value)
    }

    @Test
    fun replacesReportsTheInstalledVersion() = runTest {
        val app = app()
        assertEquals(emptyList(), app.importer.ready("a.js").replaces)
        app.importer.install(app.importer.ready("a.js"))

        val pending = app.importer.ready("a.js", script(version = "2.0.0"))

        assertEquals(listOf("1.0.0"), pending.replaces.map { it.version })
        assertEquals("2.0.0", pending.manifest.version)
    }

    // The app tells sources apart by name, so two with one name would share their favorites.
    @Test
    fun anImportReplacesTheImportedOneWithItsName() = runTest {
        val app = app()
        app.importer.install(app.importer.ready("old.js", script("Moon", "1.0.0")))

        val pending = app.importer.ready("new.js", script("Moon", "2.0.0"))
        assertEquals(listOf("old"), pending.replaces.map { it.id })
        assertEquals(listOf("old.js"), files())
        app.importer.install(pending)

        assertEquals(listOf("new.js"), files())
        assertEquals(listOf("new"), app.registered())
        assertEquals(setOf("new"), app.importer.importedIds.value)
    }

    @Test
    fun aBundledExtensionWithTheSameNameIsNotReplaced() = runTest {
        bundle("example.js", script("Moon"))
        val app = app()
        app.importer.loadBundled()

        assertEquals(emptyList(), app.importer.ready("new.js", script("Moon")).replaces)
    }

    @Test
    fun savedScriptsThatShareANameKeepLoading() = runTest {
        File(dir, "a.js").writeText(script("Moon", "1.0.0"))
        File(dir, "b.js").writeText(script("Moon", "2.0.0"))
        val app = app()

        app.importer.loadInstalled()

        assertEquals(listOf("a", "b"), app.registered())
        assertEquals(emptyList(), app.importer.failures.value)
        assertEquals(listOf("a.js", "b.js"), files())
        // An update of one takes the place of both, and says so.
        val pending = app.importer.ready("b.js", script("Moon", "3.0.0"))
        assertEquals(listOf("b", "a"), pending.replaces.map { it.id })
        app.importer.install(pending)
        assertEquals(listOf("b.js"), files())
        assertEquals(listOf("b"), app.registered())
    }

    // The check ran before the saved scripts were loaded, so nobody agreed to losing this one.
    @Test
    fun onlyWhatTheCheckNamedIsReplacedForItsName() = runTest {
        File(dir, "a.js").writeText(script("Moon"))
        val app = app()
        val pending = app.importer.ready("b.js", script("Moon"))
        app.importer.loadInstalled()

        app.importer.install(pending)

        assertEquals(listOf("a.js", "b.js"), files())
    }

    @Test
    fun theSavedScriptsCountAsLoadedEvenWhenTheyFail() = runTest {
        File(dir, "broken.js").writeText("function (")
        val app = app()
        assertFalse(app.importer.hasLoadedInstalled.value)

        app.importer.loadInstalled()

        assertTrue(app.importer.hasLoadedInstalled.value)
    }

    @Test
    fun removeDeletesFileAndUnloads() = runTest {
        val app = app()
        app.importer.install(app.importer.ready("a.js", manifestJson = manifest("same")))

        assertTrue(app.importer.remove("same"))

        assertEquals(emptyList(), files())
        assertEquals(emptyList(), app.registered())
        assertEquals(emptySet(), app.importer.importedIds.value)
    }

    @Test
    fun removeFailedDeletesTheFileAndClearsTheFailure() = runTest {
        File(dir, "broken.js").writeText("function (")
        File(dir, "broken.manifest.json").writeText(manifest("broken"))
        val app = app()
        app.importer.loadInstalled()
        assertEquals(listOf("broken.js"), app.importer.failures.value.map { it.fileName })

        app.importer.removeFailed("broken.js")

        assertEquals(emptyList(), files())
        assertEquals(emptyList(), app.importer.failures.value)
        val restarted = app()
        restarted.importer.loadInstalled()
        assertEquals(emptyList(), restarted.importer.failures.value)
        assertEquals(emptyList(), restarted.registered())
    }

    @Test
    fun removeFailedIgnoresAWorkingScript() = runTest {
        val app = app()
        app.importer.install(app.importer.ready("a.js"))

        app.importer.removeFailed("a.js")

        assertEquals(listOf("a.js"), files())
        assertEquals(listOf("a"), app.registered())
    }

    @Test
    fun removeFailedKeepsAWorkingScriptNamedLikeABrokenBundledOne() = runTest {
        bundle("a.js", "function (")
        val app = app()
        app.importer.install(app.importer.ready("a.js"))
        app.importer.loadBundled()

        app.importer.removeFailed("a.js")

        assertEquals(listOf("a.js"), files())
    }

    @Test
    fun aBrokenSavedScriptStaysListedWhenTheBundledOneOfTheSameNameLoads() = runTest {
        File(dir, "example.js").writeText("function (")
        bundle("example.js", script())
        val app = app()

        app.importer.loadInstalled()
        app.importer.loadBundled()

        assertEquals(listOf("example.js"), app.importer.failures.value.map { it.fileName })
        app.importer.removeFailed("example.js")
        assertEquals(emptyList(), files())
        assertEquals(emptyList(), app.importer.failures.value)
        assertEquals(listOf("example"), app.registered())
    }

    @Test
    fun aBrokenBundledScriptNeverDeletesTheSavedOneOfTheSameName() = runTest {
        File(dir, "a.js").writeText(script())
        bundle("a.js", "function (")
        val app = app()
        app.importer.loadBundled()

        app.importer.removeFailed("a.js")

        assertEquals(listOf("a.js"), files())
    }

    @Test
    fun loadingAgainUnloadsAScriptWhoseFileIsGone() = runTest {
        File(dir, "a.js").writeText(script())
        File(dir, "broken.js").writeText("function (")
        val app = app()
        app.importer.loadInstalled()

        File(dir, "a.js").delete()
        File(dir, "broken.js").delete()
        app.importer.loadInstalled()

        assertEquals(emptyList(), app.registered())
        assertEquals(emptySet(), app.importer.importedIds.value)
        assertEquals(emptyList(), app.importer.failures.value)
    }

    @Test
    fun loadingAgainUnloadsAScriptThatNoLongerLoads() = runTest {
        File(dir, "a.js").writeText(script())
        val app = app()
        app.importer.loadInstalled()

        File(dir, "a.js").writeText("function (")
        app.importer.loadInstalled()

        assertEquals(emptyList(), app.registered())
        assertEquals(emptySet(), app.importer.importedIds.value)
        assertEquals(listOf("a.js"), app.importer.failures.value.map { it.fileName })
    }

    @Test
    fun checkingLeavesNoThreadBehind() = runBlocking {
        val importer = app().importer

        importer.ready("checkedgood.js")
        assertTrue(importer.checkFile("checkedbad.js", "function (", null) is JsImportResult.Invalid)

        assertNoThreadStartingWith("quickjs-checked")
    }

    @Test
    fun bundledExtensionCannotBeRemoved() = runTest {
        bundle("example.js", script())
        val app = app()
        app.importer.loadBundled()

        assertFalse(app.importer.remove("example"))

        assertEquals(listOf("example"), app.registered())
        assertEquals(emptySet(), app.importer.importedIds.value)
    }

    @Test
    fun loadBundledCanPickOneSource() = runTest {
        bundle("one.js", script())
        bundle("two.js", script())
        val app = app()

        app.importer.loadBundled("two")

        assertEquals(listOf("two"), app.registered())
    }

    @Test
    fun anImportReplacesABundledExtensionWhateverTheLoadOrder() = runTest {
        bundle("example.js", script(version = "1.0.0"))
        val first = app()
        first.importer.loadBundled()
        val pending = first.importer.ready("example.js", script(version = "2.0.0"))
        assertEquals(listOf("1.0.0"), pending.replaces.map { it.version })
        first.importer.install(pending)

        val second = app()
        second.importer.loadInstalled()
        second.importer.loadBundled()

        assertEquals("2.0.0", second.repository.extensions.value.single().manifest.version)
        assertEquals(setOf("example"), second.importer.importedIds.value)
    }

    @Test
    fun companionManifestWinsAndIsSaved() = runTest {
        val app = app()
        val pending = app.importer.ready("a.js", manifestJson = manifest("chosen", "3.0.0"))
        assertEquals("From manifest", pending.manifest.name)
        app.importer.install(pending)

        assertEquals(listOf("a.js", "a.manifest.json"), files())
        val restarted = app()
        restarted.importer.loadInstalled()
        assertEquals("3.0.0", restarted.repository.extensions.value.single().manifest.version)
    }

    @Test
    fun installAndStartupLoadingCanOverlap() = runTest {
        File(dir, "a.js").writeText(script())
        val app = app()
        val pending = app.importer.ready("b.js")

        listOf(async { app.importer.loadInstalled() }, async { app.importer.install(pending) }).awaitAll()

        assertEquals(listOf("a", "b"), app.registered())
        assertEquals(setOf("a", "b"), app.importer.importedIds.value)
    }

    @Test
    fun startupLoadsBundledThenSavedScripts() = runTest {
        bundle("example.js", script(version = "1.0.0"))
        val app = app()
        app.importer.install(app.importer.ready("example.js", script(version = "2.0.0")))
        val restarted = app()

        restarted.importer.loadAtStartup(onFailure = { throw it }) { loadBundled() }

        assertEquals(listOf("2.0.0"), restarted.repository.extensions.value.map { it.manifest.version })
    }

    @Test
    fun startupLoadsSavedScriptsWhenTheBundledStepFails() = runTest {
        app().importer.apply { install(ready("saved.js")) }
        val restarted = app()
        val failures = mutableListOf<String?>()

        restarted.importer.loadAtStartup(onFailure = { failures += it.message }) { error("no bundled scripts") }

        assertEquals(listOf("saved"), restarted.registered())
        assertEquals(listOf<String?>("no bundled scripts"), failures)
    }

    @Test
    fun startupStopsWhenCancelled() = runTest {
        app().importer.apply { install(ready("saved.js")) }
        val restarted = app()

        assertFailsWith<CancellationException> {
            restarted.importer.loadAtStartup(onFailure = {}) { throw CancellationException() }
        }

        assertEquals(emptyList(), restarted.registered())
    }
}
