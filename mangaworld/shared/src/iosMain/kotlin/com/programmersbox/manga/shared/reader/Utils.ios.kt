package com.programmersbox.manga.shared.reader

actual fun sanitizePath(path: String): String =
    if (path.startsWith("file://")) path else "file://" + path.replace(" ", "%20")
