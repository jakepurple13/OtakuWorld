package com.programmersbox.kmpuiviews.releasenotes

/**
 * The name of the changelog version matching [offeredVersion] (a leading `v` and any `-suffix` are ignored),
 * or `null` when it is not in [versions] and the caller should open the full list instead.
 */
fun whatsNewTarget(versions: List<ChangelogVersion>?, offeredVersion: String?): String? {
    if (versions == null || offeredVersion == null) return null
    val wanted = offeredVersion.normalizedVersion()
    return versions.firstOrNull { it.name.normalizedVersion() == wanted }?.name
}

private fun String.normalizedVersion() = removePrefix("v").substringBefore('-')
