package com.programmersbox.lnreader.repo

import kotlinx.serialization.Serializable
import okio.ByteString.Companion.encodeUtf8

/** One plugin in the index of a repo. [lang] is the name of the language, and [url] is the plugin's code. */
@Serializable
data class LnPluginEntry(
    val id: String,
    val name: String,
    val site: String,
    val lang: String,
    val version: String,
    val url: String,
    val iconUrl: String = "",
)

/** Whether [id] can be used as a folder name. */
internal fun isSafePluginId(id: String): Boolean = SAFE_ID.matches(id) && !id.startsWith(".")

private val SAFE_ID = Regex("[A-Za-z0-9._-]+")

fun lnPackageName(repoKey: String, id: String): String = "lnreader.${repoKey.sha256Hex().take(8)}.$id"

internal fun String.sha256Hex(): String = encodeUtf8().sha256().hex()

/**
 * What the user's trust and a plugin's saved data belong to: `github.com/<owner>/<repo>` in lower case for a file in a
 * branch or tag of a GitHub repo, because those links change with each release, and the full link for everything else.
 */
fun lnRepoKey(url: String): String =
    githubRepo(url)?.let { "github.com/${it.owner.lowercase()}/${it.name.lowercase()}" } ?: url.trim()

internal class GithubRepo(val owner: String, val name: String)

/**
 * The GitHub repo whose owner controls the file at [url], or null if there is any doubt. A wrong answer would let a
 * link use the trust that the user gave to another repo.
 */
internal fun githubRepo(url: String): GithubRepo? {
    val link = url.trim()
    if (!link.startsWith(HTTPS, ignoreCase = true)) return null
    val address = link.substring(HTTPS.length).substringBefore('#').substringBefore('?')
    // Encoded characters, backslashes and dot segments can make a client open another path than the one read here.
    if (address.any { it !in '!'..'~' || it == '%' || it == '\\' }) return null
    val segments = address.split('/')
    if (segments.any { it == "." || it == ".." }) return null
    // User info or a port makes the host differ.
    val file = when (segments[0].lowercase()) {
        "raw.githubusercontent.com" -> segments.drop(3)
        "github.com" -> if (segments.getOrNull(3) == "raw") segments.drop(4) else return null
        else -> return null
    }
    val (owner, name) = segments.drop(1)
    if (!GITHUB_NAME.matches(owner) || !GITHUB_NAME.matches(name) || !isBranchOrTag(file)) return null
    return GithubRepo(owner, name)
}

/**
 * GitHub also serves pull requests, and commits of forks, under the link of the original repo. Anyone can make those.
 * [file] is the branch or tag followed by the path.
 */
private fun isBranchOrTag(file: List<String>): Boolean {
    if (file.size < 2) return false
    val first = file[0].lowercase()
    return when {
        !GITHUB_NAME.matches(first) || first == "pull" || COMMIT.matches(first) -> false
        first == "refs" -> file[1] == "heads" || file[1] == "tags"
        else -> true
    }
}

private const val HTTPS = "https://"
private val GITHUB_NAME = Regex("[A-Za-z0-9._-]+")
private val COMMIT = Regex("[0-9a-f]{4,64}")
