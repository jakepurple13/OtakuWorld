package com.programmersbox.novel.shared.reader.html

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.programmersbox.kmpuiviews.utils.composables.imageloaders.ImageLoaderChoice
import com.programmersbox.novel.shared.reader.translate.ScrollAnchor
import com.programmersbox.novel.shared.reader.translate.SideBySideColumnWidth
import com.programmersbox.novel.shared.reader.translate.TranslatedBlock
import com.programmersbox.novel.shared.reader.translate.rememberTranslatedBlocks
import com.programmersbox.novel.shared.translate.NovelShow
import com.programmersbox.novel.shared.translate.NovelTranslation
import io.ktor.http.Url
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.reader_image_failed
import otakuworld.kmpuiviews.generated.resources.reader_image_tap_to_load
import otakuworld.kmpuiviews.generated.resources.reader_show_more
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal val MaxColumnWidth = 720.dp
private val TextPadding = 8.dp
private val ImagePlaceholderHeight = 140.dp

private const val MAX_SPACER_PIXELS = 2f
private const val MAX_IMAGE_HEIGHT = 100_000f

/** 80 MB. Android cannot draw a bitmap of more than 100 MB. */
private const val MAX_DECODED_PIXELS = 20_000_000f

/**
 * How many blocks a chapter shows at first, and how many more each time. They are all laid out at once, which takes a fast computer
 * 0.2 s for this many and a phone several times that. A list item or a table row is a block too, so nested content counts in full.
 */
internal const val BLOCK_STEP = 1_000

/** The images of a chapter that load by themselves. */
private const val MAX_AUTO_IMAGES = 60

/** Deeper lists are not indented further, so that their text keeps some width. */
private const val MAX_LIST_INDENT = 5

/**
 * A chapter in a centred column. A tap on anything but a link calls [onTap]. [headers] go with the image requests. An image that
 * loads while [animateImages] is false takes its place at once. When there are more than [limit] blocks, the rest is behind a
 * button that calls [onShowMore].
 *
 * With a [translation], the blocks show what it has for them as [show] says, while [isLive]. A page that isn't live any more, as
 * another chapter took its place, stays as it is. [anchor] keeps the place in the scrolling column around this one. [onHold] is for
 * holding or right-clicking a translated block, and [held] is the block to mark as the one that was held.
 */
@Composable
fun ChapterBlocks(
    blocks: List<ChapterBlock>,
    textSize: Float,
    headers: Map<String, String>,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    animateImages: () -> Boolean = { true },
    limit: Int = Int.MAX_VALUE,
    onShowMore: () -> Unit = {},
    translation: NovelTranslation? = null,
    show: NovelShow = NovelShow.Translation,
    anchor: ScrollAnchor? = null,
    onHold: ((index: Int) -> Unit)? = null,
    held: () -> Int? = { null },
    isLive: () -> Boolean = { true },
) {
    val translated = if (translation == null) null else rememberTranslatedBlocks(translation, show, anchor, isLive, onHold, held)
    val clickAction = Modifier.tapAction(onTap)
    val shownBlocks = remember(blocks, limit) { blocks.take(limit) }
    val lastAutoImage = remember(blocks) {
        blocks.indices.filter { blocks[it] is ChapterBlock.Image }.getOrElse(MAX_AUTO_IMAGES - 1) { blocks.lastIndex }
    }
    val imageHeaders = remember(headers) { headers.filter { (name, value) -> isHeader(name, value) } }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier
            .fillMaxWidth()
            .chapterTap(onTap),
    ) {
        Column(
            Modifier
                .widthIn(max = if (translated?.show == NovelShow.SideBySide) SideBySideColumnWidth else MaxColumnWidth)
                .fillMaxWidth()
        ) {
            shownBlocks.forEachIndexed { index, block ->
                val loadImage = index <= lastAutoImage
                if (translated == null) {
                    Block(block, textSize, imageHeaders, clickAction, animateImages, loadImage)
                } else {
                    TranslatedBlock(translated, index, block, textSize, imageHeaders, clickAction, animateImages, loadImage)
                }
            }
            if (shownBlocks.size < blocks.size) {
                FilledTonalButton(onClick = onShowMore, modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 16.dp)) {
                    Text(stringResource(Res.string.reader_show_more))
                }
            }
        }
    }
}

/** Calls [onTap] for taps that nothing inside used, without joining the content into one item for screen readers. */
@Composable
internal fun Modifier.chapterTap(onTap: () -> Unit): Modifier {
    val currentOnTap by rememberUpdatedState(onTap)
    return pointerInput(Unit) { detectTapGestures { currentOnTap() } }
}

/**
 * Lets a screen reader do what [chapterTap] does. It goes on each text, because a clickable parent would make a screen reader
 * read everything in it as one item.
 */
@Composable
internal fun Modifier.tapAction(onTap: () -> Unit): Modifier {
    val currentOnTap by rememberUpdatedState(onTap)
    return then(
        remember {
            Modifier.semantics {
                onClick {
                    currentOnTap()
                    true
                }
            }
        }
    )
}

/** Text is [textScale] times its size, in [color] when that is given, with [endGap] below it instead of its own space. */
@Composable
internal fun Block(
    block: ChapterBlock,
    textSize: Float,
    headers: Map<String, String>,
    clickAction: Modifier,
    animateImages: () -> Boolean,
    loadImage: Boolean,
    textScale: Float = 1f,
    color: Color = Color.Unspecified,
    endGap: Dp? = null,
) {
    val gap = endGap ?: with(LocalDensity.current) { (textSize * 0.75f).sp.toDp() }
    val textModifier = Modifier.padding(start = TextPadding, end = TextPadding, bottom = gap)
    when (block) {
        is ChapterBlock.Paragraph -> BodyText(block.text, textSize * textScale, textModifier.fillMaxWidth().then(clickAction), color)
        is ChapterBlock.Heading -> Heading(block, textSize * textScale, textModifier.fillMaxWidth().then(clickAction), color)
        is ChapterBlock.Quote -> {
            val barColor = MaterialTheme.colorScheme.outlineVariant
            BodyText(
                text = block.text,
                textSize = textSize * textScale,
                color = color.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant },
                modifier = textModifier
                    .fillMaxWidth()
                    .drawBehind {
                        val width = 3.dp.toPx()
                        val x = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - width
                        drawRect(barColor, topLeft = Offset(x, 0f), size = Size(width, size.height))
                    }
                    .padding(start = 17.dp, top = 2.dp, bottom = 2.dp)
                    .then(clickAction),
            )
        }

        is ChapterBlock.ListItem -> ListItem(block, textSize, clickAction, textScale, color, endGap)
        is ChapterBlock.Preformatted -> Text(
            text = block.text,
            fontFamily = FontFamily.Monospace,
            fontSize = (textSize * 0.9f).sp,
            lineHeight = (textSize * 1.35f).sp,
            softWrap = false,
            modifier = textModifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.medium)
                .horizontalScroll(rememberScrollState())
                .padding(12.dp)
                .then(clickAction),
        )

        is ChapterBlock.Image -> if (loadImage) {
            ChapterImage(block, headers, gap, animateImages)
        } else {
            var tapped by rememberSaveable(block.url) { mutableStateOf(false) }
            if (tapped) ChapterImage(block, headers, gap, animateImages) else ImageToLoad(block.description, gap, onClick = { tapped = true })
        }

        ChapterBlock.Divider -> HorizontalDivider(Modifier.padding(horizontal = TextPadding).padding(top = gap / 2, bottom = gap * 1.5f))
    }
}

@Composable
private fun BodyText(text: AnnotatedString, textSize: Float, modifier: Modifier = Modifier, color: Color = Color.Unspecified) = Text(
    text = text.withLinks(),
    color = color,
    fontSize = textSize.sp,
    lineHeight = (textSize * 1.5f).sp,
    modifier = modifier,
)

@Composable
private fun Heading(block: ChapterBlock.Heading, textSize: Float, modifier: Modifier, color: Color) {
    val size = textSize * when (block.level) {
        1 -> 1.8f
        2 -> 1.65f
        3 -> 1.5f
        4 -> 1.2f
        5 -> 1.1f
        else -> 1f
    }
    Text(
        text = block.text.withLinks(),
        color = color,
        fontSize = size.sp,
        lineHeight = (size * 1.3f).sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
            .semantics { heading() }
            .padding(top = with(LocalDensity.current) { (textSize * 0.6f).sp.toDp() }),
    )
}

@Composable
private fun ListItem(
    block: ChapterBlock.ListItem,
    textSize: Float,
    clickAction: Modifier,
    textScale: Float,
    color: Color,
    endGap: Dp?,
) {
    val em = with(LocalDensity.current) { textSize.sp.toDp() }
    Row(
        horizontalArrangement = Arrangement.spacedBy(em * 0.6f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = TextPadding + em * 1.8f * block.depth.coerceAtMost(MAX_LIST_INDENT), end = TextPadding, bottom = endGap ?: (em * 0.35f))
            // Read together with its marker
            .semantics(mergeDescendants = true) {}
            .then(clickAction),
    ) {
        Text(
            text = block.marker,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = (textSize * textScale).sp,
            lineHeight = (textSize * textScale * 1.5f).sp,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = em * 1.2f),
        )
        BodyText(block.text, textSize * textScale, Modifier.weight(1f), color)
    }
}

/** The links of a chapter with their look, opened without a crash when there is nothing to open them. */
@Composable
private fun AnnotatedString.withLinks(): AnnotatedString {
    val uriHandler = LocalUriHandler.current
    val color = MaterialTheme.colorScheme.primary
    return remember(this, uriHandler, color) {
        val styles = TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline))
        mapAnnotations { range ->
            when (val link = range.item) {
                is LinkAnnotation.Url -> AnnotatedString.Range(
                    LinkAnnotation.Url(link.url, styles) { runCatching { uriHandler.openUri(link.url) } },
                    range.start,
                    range.end,
                )

                else -> range
            }
        }
    }
}

/** As high as the placeholder of an image that loads, so that a tap does not move the text. */
@Composable
private fun ImageToLoad(description: String?, gap: Dp, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        modifier = Modifier
            .padding(start = TextPadding, end = TextPadding, bottom = gap)
            .fillMaxWidth()
            .height(ImagePlaceholderHeight)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp),
    ) {
        Icon(Icons.Default.Image, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(Res.string.reader_image_tap_to_load), style = MaterialTheme.typography.labelLarge)
        if (description != null) {
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ChapterImage(block: ChapterBlock.Image, headers: Map<String, String>, gap: Dp, animateImages: () -> Boolean) {
    // Null until the placeholder shows, which it never does for a cached image
    var loading by remember(block.url) { mutableStateOf<Boolean?>(null) }
    // The desktop image loader throws while composing for an address it can't read
    var failed by remember(block.url) { mutableStateOf(runCatching { Url(block.url) }.isFailure) }
    val animate = animateImages()
    val target = if (loading == true) 0f else 1f
    val fade by animateFloatAsState(
        targetValue = target,
        animationSpec = if (animate && loading != true) MaterialTheme.motionScheme.defaultEffectsSpec() else snap(),
        label = "chapterImageFade",
    )
    // From the height of the placeholder to that of the image. The image's size itself is not animated, as it changes with the window
    val glide by animateFloatAsState(
        targetValue = target,
        animationSpec = if (animate && loading != true) MaterialTheme.motionScheme.defaultSpatialSpec() else snap(),
        label = "chapterImageGlide",
    )
    val placeholderColor = MaterialTheme.colorScheme.surfaceContainer
    val failedText = stringResource(Res.string.reader_image_failed)
    val description = if (failed) listOfNotNull(block.description, failedText).joinToString() else block.description

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                if (description != null) {
                    contentDescription = description
                    role = Role.Image
                }
            }
            // No gap below an image without a height
            .layout { measurable, constraints ->
                val image = measurable.measure(constraints)
                layout(image.width, image.height + minOf(gap.roundToPx(), image.height)) { image.place(0, 0) }
            },
    ) {
        if (failed) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TextPadding)
                    .height(ImagePlaceholderHeight)
                    .background(placeholderColor, MaterialTheme.shapes.medium),
            ) {
                Icon(
                    Icons.Default.BrokenImage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp),
                )
            }
        } else {
            val density = LocalDensity.current
            val placeholderHeight = with(density) { ImagePlaceholderHeight.toPx() }
            // Android keeps the placeholder while it fades, so it gives up its height once the image is there
            val placeholder = remember(block.url, placeholderHeight) { EmptyPainter { if (loading == false) 0f else placeholderHeight } }
            ChapterImageLoading {
                ImageLoaderChoice(
                    imageUrl = block.url,
                    name = "",
                    headers = headers,
                    contentScale = remember(density.density) { OwnSizeScale(density.density) },
                    placeHolder = {
                        DisposableEffect(Unit) {
                            loading = true
                            onDispose { loading = false }
                        }
                        placeholder
                    },
                    error = {
                        LaunchedEffect(Unit) { failed = true }
                        placeholder
                    },
                    // Only Android calls this, before the placeholder is gone
                    onImageSet = { loading = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clipToBounds()
                        .drawBehind { drawRect(placeholderColor, alpha = 1f - if (animate) fade else target) }
                        .layout { measurable, constraints ->
                            val image = measurable.measure(constraints)
                            val height = lerp(placeholderHeight, image.height.toFloat(), if (animate) glide else target)
                            layout(image.width, height.roundToInt().coerceAtLeast(0)) { image.place(0, 0) }
                        }
                        .graphicsLayer { alpha = if (animate) fade else target },
                )
            }
        }
    }
}

/** Lets the image loader keep an image's own size, in pixels, instead of fitting it to the column. */
@Composable
internal expect fun ChapterImageLoading(content: @Composable () -> Unit)

/**
 * For loaders that scale while decoding: never larger than the image, and small enough that Android can draw it. A thin line keeps
 * more pixels than a spacer has, because [OwnSizeScale] only sees the size after decoding.
 */
internal fun imageDecodeScale(width: Int, height: Int, columnWidth: Int): Float =
    minOf(1f, columnWidth / width.toFloat(), sqrt(MAX_DECODED_PIXELS / (width.toFloat() * height)))
        .coerceAtLeast(minOf(1f, (MAX_SPACER_PIXELS + 2) / minOf(width, height)))

/**
 * One image pixel is one dp, as on the web, but no wider than the column. Compose cannot lay out more than about 260,000 pixels
 * in height, so very tall images get smaller. Tracking pixels and spacers get no size at all.
 */
private data class OwnSizeScale(val density: Float) : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor {
        if (srcSize.width <= MAX_SPACER_PIXELS || srcSize.height <= MAX_SPACER_PIXELS) return ScaleFactor(0f, 0f)
        val scale = minOf(density, dstSize.width / srcSize.width, MAX_IMAGE_HEIGHT / srcSize.height)
        return ScaleFactor(scale, scale)
    }
}

/** Draws nothing, and gives the image its height until it has loaded. */
private class EmptyPainter(private val height: () -> Float) : Painter() {
    override val intrinsicSize get() = Size(1f, height())
    override fun DrawScope.onDraw() = Unit
}

/** Plugins choose the headers, and the image loader throws while composing for one that HTTP doesn't allow. */
private fun isHeader(name: String, value: String) =
    name.isNotEmpty() && name.all { it in '!'..'~' && it !in "\"(),/:;<=>?@[\\]{}" } && value.all { it in ' '..'~' || it == '\t' }
