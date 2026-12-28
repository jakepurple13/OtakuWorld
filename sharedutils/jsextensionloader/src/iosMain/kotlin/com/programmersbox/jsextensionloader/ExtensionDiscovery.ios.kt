package com.programmersbox.jsextensionloader

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

@OptIn(ExperimentalForeignApi::class)
actual class ExtensionDiscovery(
    private val extensionsDirectoryPath: String,
    private val bundledResourcesSubdirectory: String,
    private val client: HttpClient,
) {
    actual suspend fun scanLocalDirectory(): List<DiscoveredExtensionSource> {
        val fileManager = NSFileManager.defaultManager
        val fileNames = (fileManager.contentsOfDirectoryAtPath(extensionsDirectoryPath, null) as? List<String>)
            .orEmpty()
            .filter { it.endsWith(".js") || it.endsWith(".ts") }
        return fileNames.map { fileName ->
            val scriptText = read("$extensionsDirectoryPath/$fileName")
            val manifestPath = manifestPath(fileName)
            val hasManifest = fileManager.fileExistsAtPath(manifestPath)
            val manifestText = if (hasManifest) read(manifestPath) else null
            val unreadable = scriptText == null || (hasManifest && manifestText == null)
            DiscoveredExtensionSource(
                sourceId = fileName.substringBeforeLast("."),
                fileName = fileName,
                scriptText = scriptText.orEmpty(),
                companionManifestJson = manifestText,
                readError = "The file couldn't be read as UTF-8 text".takeIf { unreadable },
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
        val bundlePath = NSBundle.mainBundle.pathForResource(bundledResourcesSubdirectory, null) ?: return emptyList()
        val fileManager = NSFileManager.defaultManager
        val fileNames = (fileManager.contentsOfDirectoryAtPath(bundlePath, null) as? List<String>)
            .orEmpty()
            .filter { it.endsWith(".js") || it.endsWith(".ts") }
        return fileNames.map { fileName ->
            val scriptText = read("$bundlePath/$fileName")
            DiscoveredExtensionSource(
                sourceId = fileName.substringBeforeLast("."),
                fileName = fileName,
                scriptText = scriptText.orEmpty(),
                companionManifestJson = null,
                readError = "The file couldn't be read as UTF-8 text".takeIf { scriptText == null },
            )
        }
    }

    actual suspend fun saveLocal(source: DiscoveredExtensionSource) {
        NSFileManager.defaultManager.createDirectoryAtPath(
            path = extensionsDirectoryPath,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        write(source.scriptText, "$extensionsDirectoryPath/${source.fileName}")
        val manifestPath = manifestPath(source.fileName)
        val manifestJson = source.companionManifestJson
        if (manifestJson != null) write(manifestJson, manifestPath) else delete(manifestPath)
    }

    actual suspend fun deleteLocal(fileName: String) {
        delete("$extensionsDirectoryPath/$fileName")
        val baseName = fileName.substringBeforeLast(".")
        val fileManager = NSFileManager.defaultManager
        if (listOf("js", "ts").none { fileManager.fileExistsAtPath("$extensionsDirectoryPath/$baseName.$it") }) {
            delete(manifestPath(fileName))
        }
    }

    private fun manifestPath(fileName: String) =
        "$extensionsDirectoryPath/${fileName.substringBeforeLast(".")}.manifest.json"

    // Null when the file is missing, is a folder, or isn't UTF-8.
    private fun read(path: String): String? =
        NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)

    private fun write(text: String, path: String) {
        @Suppress("CAST_NEVER_SUCCEEDS")
        val written = (text as NSString).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
        check(written) { "Couldn't save ${path.substringAfterLast("/")}" }
    }

    private fun delete(path: String) {
        val fileManager = NSFileManager.defaultManager
        val removed = !fileManager.fileExistsAtPath(path) || fileManager.removeItemAtPath(path, null)
        check(removed) { "Couldn't delete ${path.substringAfterLast("/")}" }
    }
}
