package com.programmersbox.jsextensionloader

data class DiscoveredExtensionSource(
    val sourceId: String,
    val fileName: String,
    val scriptText: String,
    val companionManifestJson: String?,
    /** Why [scriptText] couldn't be read, when it couldn't. */
    val readError: String? = null,
)

class ExtensionDownloadException(val status: Int) : Exception("The server answered $status")

expect class ExtensionDiscovery {
    suspend fun scanLocalDirectory(): List<DiscoveredExtensionSource>
    suspend fun fetchRemote(url: String): DiscoveredExtensionSource
    suspend fun scanBundledResources(): List<DiscoveredExtensionSource>

    /** Writes the script, and its manifest if it has one, over whatever had the same name. */
    suspend fun saveLocal(source: DiscoveredExtensionSource)

    /** Deletes a saved script, and its manifest unless another script still uses it. */
    suspend fun deleteLocal(fileName: String)
}
