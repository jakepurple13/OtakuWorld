package com.programmersbox.manga.pagetranslate.readers

/** A Hugging Face model repo link: a folder ([isFolder]) or one file at [path] under [revision]. */
data class HfLink(val repo: String, val revision: String, val path: String, val isFolder: Boolean)

private val hfHosts = setOf("huggingface.co", "www.huggingface.co", "hf.co")

/**
 * Reads a Hugging Face model link: the repo page (its root folder on `main`), a folder
 * (`/tree/<rev>/<path>`) or a file (`/blob/` or `/resolve/`). Null for any other link.
 */
fun parseHfLink(url: String): HfLink? {
    val rest = url.trim().substringBefore('#').substringBefore('?').substringAfter("://", "")
    val host = rest.substringBefore('/').lowercase()
    if (host !in hfHosts) return null
    val parts = rest.substringAfter('/', "").split('/').filter { it.isNotEmpty() }
    if (parts.size < 2) return null
    val repo = "${parts[0]}/${parts[1]}"
    if (parts.size == 2) return HfLink(repo, "main", "", isFolder = true)
    val kind = parts[2]
    if (kind !in setOf("tree", "blob", "resolve") || parts.size < 4) return null
    val path = parts.drop(4).joinToString("/")
    val isFolder = kind == "tree"
    if (!isFolder && path.isEmpty()) return null
    return HfLink(repo, parts[3], path, isFolder)
}

/** The download URL of [file], a path in the repo. */
fun HfLink.resolveUrl(file: String): String = "https://huggingface.co/$repo/resolve/$revision/$file"

/** The Hugging Face API URL listing this folder. */
val HfLink.treeUrl: String
    get() = "https://huggingface.co/api/models/$repo/tree/$revision" + if (path.isEmpty()) "" else "/$path"
