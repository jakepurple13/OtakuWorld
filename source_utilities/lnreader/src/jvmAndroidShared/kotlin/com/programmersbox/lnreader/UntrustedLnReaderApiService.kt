package com.programmersbox.lnreader

import com.programmersbox.kmpmodels.KmpUntrustedApiService

/** Stands in for an installed plugin that is not a source: its repo is not trusted, or its code did not load. */
class UntrustedLnReaderApiService(
    val plugin: InstalledLnPlugin,
    override val reason: String,
    override val canTrust: Boolean,
    private val onTrust: suspend () -> Unit,
) : KmpUntrustedApiService {
    override val baseUrl: String = ""
    override val serviceName: String = "lnreader-untrusted:${plugin.entry.id}"
    override val displayName: String = plugin.entry.name
    override val notWorking: Boolean = true

    /** Trusts the plugin's repo, with everything installed from it. */
    override suspend fun trust() = onTrust()
}
