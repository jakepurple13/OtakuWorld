package com.programmersbox.anime.shared.link

import kotlinx.serialization.Serializable

/** What the phone is about to send: a backup of [backupBytes] with [backupKeys] follows as [SetupData]. */
@Serializable
data class SetupOffer(
    val backupKeys: Set<String>,
    val backupBytes: Long,
    val continueWatching: List<ContinueRow>,
    val repos: List<String>,
    val extensions: List<LinkExtension>,
    val sync: LinkSync?,
) {
    override fun toString() = "SetupOffer(backupKeys=$backupKeys, backupBytes=$backupBytes, " +
        "${continueWatching.size} rows, ${repos.size} repos, ${extensions.size} extensions)"
}

/** A `ContinueWatching` row without its database types. */
@Serializable
data class ContinueRow(
    val itemUrl: String,
    val source: String,
    val title: String,
    val imageUrl: String,
    val episodeUrl: String,
    val episodeName: String,
    val positionMs: Long,
    val durationMs: Long,
    val time: Long,
) {
    override fun toString() = "ContinueRow(source=$source)"
}

@Serializable
data class LinkExtension(val packageName: String, val name: String)

/** The fields of `SupabaseCredentials` and `SyncConfig`, and the account to sign in with. */
@Serializable
data class LinkSync(
    val projectUrl: String,
    val anonKey: String,
    val pollIntervalMs: Long,
    val maxRetries: Int,
    val initialBackoffMs: Long,
    val maxBackoffMs: Long,
    val email: String,
    val password: String,
) {
    override fun toString() = "LinkSync(…)"
}
