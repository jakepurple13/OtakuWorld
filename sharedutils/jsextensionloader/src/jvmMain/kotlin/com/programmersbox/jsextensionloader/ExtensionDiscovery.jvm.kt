package com.programmersbox.jsextensionloader

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import java.io.File
import java.io.IOException
import java.net.JarURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.jar.JarFile

actual class ExtensionDiscovery(
    private val extensionsDir: () -> File,
    private val bundledResourcesDir: String,
    private val client: HttpClient,
    private val classLoader: ClassLoader? = ExtensionDiscovery::class.java.classLoader,
) {
    actual suspend fun scanLocalDirectory(): List<DiscoveredExtensionSource> {
        val dir = extensionsDir()
        val files = dir.listFiles { file -> file.extension == "js" || file.extension == "ts" }.orEmpty()
        return files.map { file ->
            val manifestFile = File(dir, "${file.nameWithoutExtension}.manifest.json")
            var readError: String? = null
            var scriptText = ""
            var manifestText: String? = null
            try {
                scriptText = file.readText()
                manifestText = manifestFile.takeIf { it.exists() }?.readText()
            } catch (e: IOException) {
                readError = e.message ?: "The file couldn't be read"
            }
            DiscoveredExtensionSource(
                sourceId = file.nameWithoutExtension,
                fileName = file.name,
                scriptText = scriptText,
                companionManifestJson = manifestText,
                readError = readError,
            )
        }
    }

    actual suspend fun fetchRemote(url: String): DiscoveredExtensionSource {
        val response = client.get(url)
        if (!response.status.isSuccess()) throw ExtensionDownloadException(response.status.value)
        val scriptText = response.bodyAsText()
        val fileName = url.substringAfterLast("/")
        return DiscoveredExtensionSource(
            sourceId = fileName.substringBeforeLast("."),
            fileName = fileName,
            scriptText = scriptText,
            companionManifestJson = null,
        )
    }

    actual suspend fun scanBundledResources(): List<DiscoveredExtensionSource> {
        val loader = classLoader ?: return emptyList()
        val resourceUrl = loader.getResource(bundledResourcesDir) ?: return emptyList()

        // Resources shipped by a dependency module (like this module's own bundled sample
        // extension, consumed by an app that depends on it) arrive on the runtime classpath
        // packaged inside that dependency's jar, not as a plain exploded directory — a
        // `jar:` URL, which `File(url.toURI())` cannot handle ("URI is not hierarchical").
        // Enumerate jar entries directly in that case; fall back to a plain directory
        // listing otherwise (e.g. exploded classes during local test/IDE runs).
        val fileNames = if (resourceUrl.protocol == "jar") {
            listJarEntryFileNames(resourceUrl)
        } else {
            File(resourceUrl.toURI())
                .listFiles { file -> file.extension == "js" || file.extension == "ts" }
                .orEmpty()
                .map { it.name }
        }

        return fileNames.map { fileName ->
            val scriptText = loader.getResourceAsStream("$bundledResourcesDir/$fileName")
                ?.bufferedReader()
                ?.use { it.readText() }
                .orEmpty()
            DiscoveredExtensionSource(
                sourceId = fileName.substringBeforeLast("."),
                fileName = fileName,
                scriptText = scriptText,
                companionManifestJson = null,
            )
        }
    }

    private fun listJarEntryFileNames(resourceUrl: URL): List<String> {
        // Through a URI, not the URL's raw path: that keeps escapes like %20, so a jar under a path with a
        // space (an app renamed "AnimeWorld Nightly.app") would not be found.
        val jarFileUrl = (resourceUrl.openConnection() as JarURLConnection).jarFileURL
        return JarFile(File(jarFileUrl.toURI())).use { jarFile ->
            jarFile.entries().asSequence()
                .map { it.name }
                .filter { it.startsWith("$bundledResourcesDir/") && !it.endsWith("/") }
                .map { it.substringAfterLast("/") }
                .filter { it.endsWith(".js") || it.endsWith(".ts") }
                .toList()
        }
    }

    actual suspend fun saveLocal(source: DiscoveredExtensionSource) {
        val dir = extensionsDir()
        dir.mkdirs()
        replaceText(File(dir, source.fileName), source.scriptText)
        val manifestFile = File(dir, "${source.fileName.substringBeforeLast(".")}.manifest.json")
        val manifestJson = source.companionManifestJson
        if (manifestJson != null) replaceText(manifestFile, manifestJson) else delete(manifestFile)
    }

    actual suspend fun deleteLocal(fileName: String) {
        val dir = extensionsDir()
        delete(File(dir, fileName))
        val baseName = fileName.substringBeforeLast(".")
        if (listOf("js", "ts").none { File(dir, "$baseName.$it").exists() }) {
            delete(File(dir, "$baseName.manifest.json"))
        }
    }

    // Written beside the target and moved over it, so a failed write leaves the old file whole.
    private fun replaceText(target: File, text: String) {
        val temporary = File.createTempFile(".import-", ".tmp", target.parentFile)
        try {
            temporary.writeText(text)
            Files.move(temporary.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            temporary.delete()
        }
    }

    private fun delete(file: File) {
        if (!file.delete() && file.exists()) throw IOException("Couldn't delete ${file.name}")
    }
}
