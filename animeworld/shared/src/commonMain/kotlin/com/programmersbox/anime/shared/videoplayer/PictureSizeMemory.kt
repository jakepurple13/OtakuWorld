package com.programmersbox.anime.shared.videoplayer

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

private val pictureSizeJson = Json { ignoreUnknownKeys = true }
private val pictureSizeSerializer = MapSerializer(String.serializer(), PictureSize.serializer())

/** Decodes the stored per-show picture sizes; a corrupt or unreadable store reads as empty. */
fun decodePictureSizes(json: String): Map<String, PictureSize> =
    runCatching { pictureSizeJson.decodeFromString(pictureSizeSerializer, json) }
        .getOrDefault(emptyMap())

/** Encodes per-show picture sizes for storage; see [decodePictureSizes]. */
fun encodePictureSizes(map: Map<String, PictureSize>): String =
    runCatching { pictureSizeJson.encodeToString(pictureSizeSerializer, map) }
        .getOrDefault("{}")

/**
 * Returns a copy with [size] remembered for [showUrl]. A null [showUrl] returns this map unchanged;
 * a null or [PictureSize.Default] [size] forgets the show's entry.
 */
fun Map<String, PictureSize>.withPictureSize(showUrl: String?, size: PictureSize?): Map<String, PictureSize> {
    if (showUrl == null) return this
    return if (size == null || size == PictureSize.Default) this - showUrl else this + (showUrl to size)
}

/** The remembered picture size for [showUrl], or [PictureSize.Default] when none (or [showUrl] is null). */
fun Map<String, PictureSize>.pictureSizeFor(showUrl: String?): PictureSize =
    showUrl?.let { this[it] } ?: PictureSize.Default
