package com.programmersbox.novel.shared.reader.html

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.bumptech.glide.request.RequestOptions
import com.skydoves.landscapist.glide.LocalGlideRequestOptions

/** By default Glide enlarges a small image to the width it is asked for, which hides the image's own size. */
private object OwnSizeStrategy : DownsampleStrategy() {
    override fun getScaleFactor(sourceWidth: Int, sourceHeight: Int, requestedWidth: Int, requestedHeight: Int) =
        imageDecodeScale(sourceWidth, sourceHeight, requestedWidth)

    override fun getSampleSizeRounding(sourceWidth: Int, sourceHeight: Int, requestedWidth: Int, requestedHeight: Int) =
        SampleSizeRounding.QUALITY
}

private val chapterImageOptions = RequestOptions().downsample(OwnSizeStrategy)

@Composable
internal actual fun ChapterImageLoading(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalGlideRequestOptions provides chapterImageOptions, content = content)
