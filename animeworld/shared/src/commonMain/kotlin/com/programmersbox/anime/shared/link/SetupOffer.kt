package com.programmersbox.anime.shared.link

import kotlinx.serialization.Serializable

/** Before everything that depends on it, or the TV would record what the phone doesn't. */
const val INCOGNITO_KEY = "incognito_sources.json"

/** What the phone can send, with the [keys] of a backup that belong to it. The TV restores no others. */
enum class SetupPart(vararg keys: String) {
    /** With the installed extensions and the repos. */
    Extensions("source_order.json", "skipped_update_sources.json"),
    Library("favorites.json", "lists.json", "notes.json", "bookmarks.json", "notifications.json"),

    /** With the Continue watching rows. */
    History("chapters_watched.json", "recently_viewed.json", "history.json", "heat_map.json"),
    Sync;

    val keys: Set<String> = keys.toSet()
}

/** The keys of a backup with these [parts]. */
fun setupKeys(parts: Set<SetupPart>): Set<String> {
    val keys = parts.flatMapTo(mutableSetOf()) { it.keys }
    return if (keys.isEmpty()) keys else keys + INCOGNITO_KEY
}

/** What the phone is about to send: a backup of [backupBytes] with [backupKeys] follows as [SetupData]. */
@Serializable
data class SetupOffer(
    val backupKeys: Set<String>,
    val backupBytes: Long,
    val continueWatching: List<ContinueRow>,
    val repos: List<String>,
    val extensions: List<LinkExtension>,
    val sync: LinkSync?,
    /** Another one for each setup. */
    val id: Long = 0,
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
