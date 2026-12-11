package com.programmersbox.kmpuiviews.downloads

import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files

object DownloadSidecars {
    const val CHAPTER_FILE = ".otaku.json"
    private const val SUFFIX = ".otaku.json"
    private const val MAX_DEPTH = 3
    private const val CHAPTER_DEPTH = 2

    /** Markers of a chapter still downloading: its folder is never swept. */
    val IN_PROGRESS = setOf(".incomplete", ".downloading")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun chapterFile(chapterFolder: File): File = File(chapterFolder, CHAPTER_FILE)

    fun videoFile(video: File): File = File(video.parentFile, video.nameWithoutExtension + SUFFIX)

    fun write(target: File, sidecar: DownloadSidecar) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(json.encodeToString(DownloadSidecar.serializer(), sidecar))
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    fun read(target: File): DownloadSidecar? = runCatching {
        json.decodeFromString(DownloadSidecar.serializer(), target.readText())
    }.getOrNull()

    /**
     * The downloaded folder of each chapter in [byName] (chapter url to the `root/<title>/<chapter>`
     * folder its names give), keyed by url. A sidecar's chapter url decides; a folder with no sidecar,
     * saved before sidecars existed, matches by name. Only folders [isComplete] accepts count.
     */
    fun chapterFolders(root: File, byName: Map<String, File>, isComplete: (File) -> Boolean): Map<String, File> {
        val bySidecar = root.listFiles().orEmpty()
            .filter { it.isDirectory }
            .flatMap { title -> title.listFiles().orEmpty().filter { it.isDirectory } }
            .mapNotNull { dir -> read(chapterFile(dir))?.let { it.chapterUrl to dir } }
            .toMap()
        return byName.mapNotNull { (url, named) ->
            val dir = bySidecar[url] ?: named.takeIf { !chapterFile(it).exists() }
            dir?.takeIf(isComplete)?.let { url to it }
        }.toMap()
    }

    /**
     * Deletes sidecars whose pages/video are gone, and chapter folders (`root/<title>/<chapter>`)
     * left with only dot-entries whose directories are all [companions] holding their manifest
     * (e.g. a translation store). A folder holding an [IN_PROGRESS] marker is kept. Links are never
     * followed. Returns the number of sidecars and folders deleted.
     */
    fun sweep(roots: List<File>, companions: List<DownloadCompanion> = emptyList()): Int =
        roots.filter { it.isDirectory }.sumOf { sweepDir(it, 0, companions) }

    private fun sweepDir(dir: File, depth: Int, companions: List<DownloadCompanion>): Int {
        val children = dir.listFiles() ?: return 0
        var deleted = 0
        if (depth < MAX_DEPTH) {
            for (f in children) if (f.isDirectory && !f.isLink()) deleted += sweepDir(f, depth + 1, companions)
        }
        for (f in children) {
            if (!f.isFile) continue
            if (f.name == CHAPTER_FILE) {
                val hasPages = children.any {
                    it != f && (!it.name.startsWith(".") || it.name in IN_PROGRESS)
                }
                if (!hasPages && f.delete()) {
                    deleted++
                    val onlyDotFiles = dir.listFiles().orEmpty().all { it.isFile && it.name.startsWith(".") }
                    if (depth > 0 && onlyDotFiles) dir.deleteRecursively()
                }
            } else if (f.name.endsWith(SUFFIX)) {
                val base = f.name.removeSuffix(SUFFIX)
                val hasVideo = children.any { it != f && it.isFile && it.nameWithoutExtension == base }
                if (base.isNotEmpty() && !hasVideo && f.delete()) deleted++
            }
        }
        if (depth == CHAPTER_DEPTH && onlyCompanionsLeft(dir, companions) && deleteNoFollow(dir)) deleted++
        return deleted
    }

    private fun onlyCompanionsLeft(dir: File, companions: List<DownloadCompanion>): Boolean {
        if (companions.isEmpty()) return false
        val entries = dir.listFiles() ?: return false
        val dirs = entries.filter { it.isDirectory }
        return dirs.isNotEmpty() &&
            entries.all { it.name.startsWith(".") && it.name !in IN_PROGRESS } &&
            dirs.all { d -> !d.isLink() && companions.any { it.dir == d.name && File(d, it.manifest).isFile } }
    }

    /** Deletes [file] and, for a real directory, its contents; a link is removed, not followed. */
    private fun deleteNoFollow(file: File): Boolean {
        if (!file.isLink() && file.isDirectory) file.listFiles()?.forEach { deleteNoFollow(it) }
        return file.delete()
    }

    private fun File.isLink(): Boolean = Files.isSymbolicLink(toPath())
}
