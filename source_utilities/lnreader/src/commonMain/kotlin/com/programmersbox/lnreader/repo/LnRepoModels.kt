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

internal const val LN_PACKAGE_PREFIX = "lnreader."

fun lnPackageName(repoKey: String, id: String): String = "$LN_PACKAGE_PREFIX${repoKey.sha256Hex().take(8)}.$id"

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
    val segments = link.substring(HTTPS.length).substringBefore('#').substringBefore('?').split('/')
    if (segments.size < 3) return null
    // User info or a port makes the host differ.
    val file = when (segments[0].lowercase()) {
        "raw.githubusercontent.com" -> segments.drop(3)
        "github.com" -> if (segments.getOrNull(3) == "raw") segments.drop(4) else return null
        else -> return null
    }
    // Dot segments, encoded characters and backslashes can make a client open another path than the one read here.
    if (segments.drop(1).any { !GITHUB_NAME.matches(it) || it == "." || it == ".." }) return null
    return if (isInBranchOrTag(file)) GithubRepo(segments[1], segments[2]) else null
}

/**
 * GitHub also serves pull requests, and commits of forks, under the link of the original repo. Anyone can make those,
 * so [file], the branch or tag followed by the path, must have nothing in it that can name a commit. Where the name
 * ends and the path starts is not known, so most rules apply to every segment.
 */
private fun isInBranchOrTag(file: List<String>): Boolean {
    val segments = file.map { it.lowercase() }
    if (segments.any { it == "pull" || it == "pulls" || it.endsWith("_head") || FULL_HASH.matches(it) || DESCRIBED_HASH in it }) {
        return false
    }
    if (segments.firstOrNull() == "refs" && segments.getOrNull(1) !in setOf("heads", "tags")) return false
    val name = segments.dropWhile { it == "refs" || it == "heads" || it == "tags" }
    return name.size >= 2 && !SHORT_HASH.matches(name[0])
}

private const val HTTPS = "https://"

/** Leaves out what git reads as an operator, such as `^`, `~`, `@` and `:`. */
private val GITHUB_NAME = Regex("[A-Za-z0-9._-]+")
private val FULL_HASH = Regex("[0-9a-f]{40}|[0-9a-f]{64}")
private val SHORT_HASH = Regex("[0-9a-f]{4,64}")

/** `git describe` prints `<tag>-<count>-g<hash>`, and git only looks at the hash when it reads that. */
private val DESCRIBED_HASH = Regex("-g[0-9a-f]{4}")
