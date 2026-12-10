package com.programmersbox.manga.shared.downloads

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import com.programmersbox.manga.shared.reader.sanitizePath
import io.kamel.image.KamelImage
import io.kamel.image.asyncPainterResource

@Composable
internal actual fun ChapterPageThumbnail(path: String, colorFilter: ColorFilter?, modifier: Modifier) {
    KamelImage(
        resource = { asyncPainterResource(sanitizePath(path)) },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        colorFilter = colorFilter,
        modifier = modifier
    )
}
