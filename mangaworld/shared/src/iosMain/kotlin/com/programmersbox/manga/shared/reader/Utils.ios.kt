package com.programmersbox.manga.shared.reader

import platform.Foundation.NSURL

actual fun sanitizePath(path: String): String =
    if (path.startsWith("file://")) path else NSURL.fileURLWithPath(path).absoluteString ?: path
