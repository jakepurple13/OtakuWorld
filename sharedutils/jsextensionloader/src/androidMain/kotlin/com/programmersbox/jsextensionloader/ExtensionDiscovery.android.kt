package com.programmersbox.jsextensionloader

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import java.io.File
import java.io.IOException

actual class ExtensionDiscovery(
    private val context: Context,
    private val extensionsSubDir: String,
    private val client: HttpClient,
) {
    actual suspend fun scanLocalDirectory(): List<DiscoveredExtensionSource> {
        val dir = File(context.filesDir, extensionsSubDir)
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

    // Bundled scripts ship as res/raw entries rather than assets/ - the AGP Kotlin
    // Multiplatform Android Library plugin (com.android.kotlin.multiplatform.library)
    // has no assets-merging support, so anything placed under androidMain/assets is
    // silently dropped from the APK. res/raw strips extensions from resource names,
    // so every bundled entry is treated as a plain .js source.
    actual suspend fun scanBundledResources(): List<DiscoveredExtensionSource> {
        return R.raw::class.java.fields.map { field ->
            val resId = field.getInt(null)
            val resourceName = context.resources.getResourceEntryName(resId)
            val scriptText = context.resources.openRawResource(resId).bufferedReader().use { it.readText() }
            DiscoveredExtensionSource(
                sourceId = resourceName,
                fileName = "$resourceName.js",
                scriptText = scriptText,
                companionManifestJson = null,
            )
        }
    }

    actual suspend fun saveLocal(source: DiscoveredExtensionSource) {
        val dir = File(context.filesDir, extensionsSubDir)
        dir.mkdirs()
        replaceText(File(dir, source.fileName), source.scriptText)
        val manifestFile = File(dir, "${source.fileName.substringBeforeLast(".")}.manifest.json")
        val manifestJson = source.companionManifestJson
        if (manifestJson != null) replaceText(manifestFile, manifestJson) else delete(manifestFile)
    }

    actual suspend fun deleteLocal(fileName: String) {
        val dir = File(context.filesDir, extensionsSubDir)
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
            if (!temporary.renameTo(target)) throw IOException("Couldn't save ${target.name}")
        } finally {
            temporary.delete()
        }
    }

    private fun delete(file: File) {
        if (!file.delete() && file.exists()) throw IOException("Couldn't delete ${file.name}")
    }
}
