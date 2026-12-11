package com.programmersbox.manga.shared.translate

import com.programmersbox.manga.shared.reader.sanitizePath
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.list
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.toKotlinxIoPath

/**
 * The reader's page URLs for the downloaded chapter in [folder], in reading order. Hidden entries
 * (the download marker, `.translated/`) aren't pages. Chapter jobs name pages with this too, so a
 * page's store key matches the reader's. Blocking IO; throws when the folder can't be listed.
 */
fun chapterPageUrls(folder: String): List<String> =
    PlatformFile(folder)
        .list()
        .filterNot { f -> f.name.startsWith(".") }
        .sortedBy { f -> f.name.split(".").first().toIntOrNull() ?: 0 }
        .map { sanitizePath(it.toKotlinxIoPath().toString()) }
