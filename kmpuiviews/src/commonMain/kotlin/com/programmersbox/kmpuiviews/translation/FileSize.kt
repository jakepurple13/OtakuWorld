package com.programmersbox.kmpuiviews.translation

/** Decimal size: "10.5 MB", or "49 KB" under 0.1 MB. */
fun fileSize(bytes: Long): String {
    if (bytes < 100_000) return "${(bytes + 500) / 1000} KB"
    val tenths = (bytes + 50_000) / 100_000
    return "${tenths / 10}.${tenths % 10} MB"
}
