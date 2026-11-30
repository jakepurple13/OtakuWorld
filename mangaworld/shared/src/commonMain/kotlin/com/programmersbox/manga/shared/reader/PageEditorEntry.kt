package com.programmersbox.manga.shared.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLocaleList
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.mangasettings.ReaderType
import com.programmersbox.manga.shared.pageeditor.EditOp
import com.programmersbox.manga.shared.pageeditor.PageEditor
import com.programmersbox.manga.shared.pageeditor.PageEditorState
import com.programmersbox.manga.shared.pageeditor.SavePageSheet
import com.programmersbox.manga.shared.pageeditor.encodePageImage
import com.programmersbox.manga.shared.pageeditor.pageFileName
import com.programmersbox.manga.shared.pageeditor.prepareExport
import com.programmersbox.manga.shared.pageeditor.renderEdited
import com.programmersbox.manga.shared.pageeditor.rememberPageImageSharer
import com.programmersbox.manga.shared.reader.curl.ExperimentalPageCurlApi
import com.programmersbox.manga.shared.reader.curl.PageCurlState
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import io.kamel.core.Resource
import io.kamel.core.config.ResourceConfigBuilder
import io.kamel.core.loadImageBitmapResource
import io.kamel.image.KamelImage
import io.kamel.image.asyncPainterResource
import io.kamel.image.config.LocalKamelConfig
import io.ktor.client.request.header
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import kotlin.math.max
import kotlin.math.min

data class VisibleItem(val index: Int, val offset: Int, val size: Int)

/** Index of the item under [y] (container px), or null over a gap. */
fun itemIndexAt(y: Float, items: List<VisibleItem>, viewportStartOffset: Int): Int? = items
    .firstOrNull {
        val top = it.offset - viewportStartOffset
        y >= top && y < top + it.size
    }
    ?.index

/** Item with the most visible pixels; ties → first. */
fun mostVisibleIndex(items: List<VisibleItem>, viewportStart: Int, viewportEnd: Int): Int? {
    var best: VisibleItem? = null
    var bestVisible = 0
    for (item in items) {
        val visible = min(item.offset + item.size, viewportEnd) - max(item.offset, viewportStart)
        if (best == null || visible > bestVisible) {
            best = item
            bestVisible = visible
        }
    }
    return best?.index
}

/** pageItems[index] as a Page, or null for transitions / out of range. */
fun List<PageItem>.pageAt(index: Int?): PageItem.Page? = index?.let { getOrNull(it) } as? PageItem.Page

enum class PageMenuStyle { Sheet, Menu }

data class PageMenuRequest(val page: PageItem.Page, val anchor: Offset, val style: PageMenuStyle)

data class PageEditRequest(val page: PageItem.Page, val origin: TransformOrigin, val mode: PageEditMode)

enum class PageEditMode { Edit, SaveOriginal, ShareOriginal, CopyOriginal }

/**
 * The page the reader shows. [pointerY] (container px) picks the List item under a press; null
 * picks the most visible one. Reads list / pager state, so call it only from a callback.
 */
@OptIn(ExperimentalPageCurlApi::class)
internal fun resolveReaderPage(
    readerType: ReaderType,
    pageItems: List<PageItem>,
    currentChapter: Int,
    listState: LazyListState,
    pagerState: PagerState,
    curlState: PageCurlState,
    pointerY: Float?,
    zoomScale: Float,
): PageItem.Page? {
    fun chapterPages() = pageItems.filterIsInstance<PageItem.Page>().filter { it.chapterListIndex == currentChapter }
    return when (readerType) {
        ReaderType.List -> {
            val info = listState.layoutInfo
            val items = info.visibleItemsInfo.map { VisibleItem(it.index, it.offset, it.size) }
            val index = if (pointerY != null && zoomScale == 1f) {
                itemIndexAt(pointerY, items, info.viewportStartOffset)
            } else {
                mostVisibleIndex(items, info.viewportStartOffset, info.viewportEndOffset)
            }
            pageItems.pageAt(index)
        }

        ReaderType.Pager -> pageItems.pageAt(pagerState.currentPage)
        ReaderType.FlipPager -> chapterPages().getOrNull(pagerState.currentPage)
        ReaderType.CurlPager -> chapterPages().getOrNull(curlState.current)
    }
}

/** Secondary-button press → [onSecondaryPress] with the position; the press is consumed. */
internal fun Modifier.onSecondaryPress(onSecondaryPress: (Offset) -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                event.changes.forEach { it.consume() }
                event.changes.firstOrNull()?.let { onSecondaryPress(it.position) }
            }
        }
    }
}

/** Long-press sheet: thumbnail, "Page N of M", title · chapter, then the three actions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageActionsSheet(
    page: PageItem.Page,
    pageCount: Int,
    title: String,
    chapterName: String?,
    headers: Map<String, String>,
    onAction: (PageEditMode) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(true),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .navigationBarsPadding(),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KamelImage(
                    resource = {
                        asyncPainterResource(page.url) {
                            requestBuilder { headers.forEach { (k, v) -> header(k, v) } }
                        }
                    },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(54.dp, 81.dp)
                        .clip(MaterialTheme.shapes.small),
                )
                Column {
                    Text("Page ${page.pageIndex + 1} of $pageCount", style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOfNotNull(title.ifEmpty { null }, chapterName).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Button(onClick = { onAction(PageEditMode.Edit) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Edit, null)
                Text("Edit & save", modifier = Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = { onAction(PageEditMode.ShareOriginal) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Share, null)
                Text("Share page", modifier = Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = { onAction(PageEditMode.SaveOriginal) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Download, null)
                Text("Save original", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** Right-click menu at [anchor] (reader container px). Desktop offers Copy image, Android Share page. */
@Composable
internal fun PageContextMenu(
    anchor: Offset,
    desktop: Boolean,
    onAction: (PageEditMode) -> Unit,
    onDismiss: () -> Unit,
) {
    Box(Modifier.offset { IntOffset(anchor.x.toInt(), anchor.y.toInt()) }) {
        DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
            DropdownMenuItem(
                text = { Text("Edit page…") },
                leadingIcon = { Icon(Icons.Default.Edit, null) },
                trailingIcon = if (desktop) {
                    { Text("E", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                } else {
                    null
                },
                onClick = { onAction(PageEditMode.Edit) },
            )
            DropdownMenuItem(
                text = { Text("Save page as…") },
                leadingIcon = { Icon(Icons.Default.Download, null) },
                onClick = { onAction(PageEditMode.SaveOriginal) },
            )
            if (desktop) {
                DropdownMenuItem(
                    text = { Text("Copy image") },
                    leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                    onClick = { onAction(PageEditMode.CopyOriginal) },
                )
            } else {
                DropdownMenuItem(
                    text = { Text("Share page") },
                    leadingIcon = { Icon(Icons.Default.Share, null) },
                    onClick = { onAction(PageEditMode.ShareOriginal) },
                )
            }
        }
    }
}

/** Loads a page through Kamel with the reader's headers; decodes off Main. */
@Composable
internal fun rememberKamelPageLoader(headers: Map<String, String>): suspend (String) -> Result<ImageBitmap> {
    val kamelConfig = LocalKamelConfig.current
    val density = LocalDensity.current
    return remember(kamelConfig, density, headers) {
        { url ->
            val requestHeaders = headers.toMap()
            // Kamel decodes in the collector's context, so collect off the main thread
            withContext(Dispatchers.Default) {
                val config = ResourceConfigBuilder(coroutineContext)
                    .apply {
                        this.density = density
                        requestBuilder { requestHeaders.forEach { (k, v) -> header(k, v) } }
                    }
                    .build()
                when (val result = kamelConfig.loadImageBitmapResource(url, config).first { it !is Resource.Loading }) {
                    is Resource.Success -> Result.success(result.value)
                    is Resource.Failure -> Result.failure(result.exception)
                    is Resource.Loading -> error("unreachable")
                }
            }
        }
    }
}

private class PendingSave(val ops: List<EditOp>, val crop: Rect)

/**
 * Loads [request]'s page, then runs its mode: editor, save sheet, or share/copy. [onDone] runs
 * once the flow ends (closed, saved, shared, or the load failed).
 *
 * [editorState] is reused when it matches the loaded page, so a holder that outlives this
 * composition (the ViewModel) keeps the edits across configuration changes; otherwise a new
 * state is made and handed to [onEditorStateCreated].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalComposeUiApi::class)
@Composable
internal fun PageEditorHost(
    request: PageEditRequest,
    title: String,
    chapterName: String?,
    headers: Map<String, String>,
    /** Desktop: share means copy to the clipboard, confirmed with "Copied page N". */
    copyToClipboard: Boolean,
    onDone: () -> Unit,
    editorState: PageEditorState? = null,
    onEditorStateCreated: (PageEditorState) -> Unit = {},
    notifier: InAppNotifier = koinInject(),
    load: suspend (String) -> Result<ImageBitmap> = rememberKamelPageLoader(headers),
) {
    val page = request.page
    val pageNumber = page.pageIndex + 1
    val sharer = rememberPageImageSharer()
    val scope = rememberCoroutineScope()
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val density = LocalDensity.current
    val localeList = LocalLocaleList.current
    // TextMeasurer's cache isn't thread-safe, and Share and Save renders can overlap: one per render
    fun newTextMeasurer() = TextMeasurer(fontFamilyResolver, localeList, density, LayoutDirection.Ltr)

    var image by remember(request) { mutableStateOf<ImageBitmap?>(null) }
    var activeState by remember(request) { mutableStateOf<PageEditorState?>(null) }
    val editorVisible = remember(request) { MutableTransitionState(false) }
    var closing by remember(request) { mutableStateOf(false) }
    var pendingSave by remember(request) { mutableStateOf<PendingSave?>(null) }

    suspend fun share(bitmap: ImageBitmap, edited: Boolean) {
        try {
            sharer.share(bitmap, pageFileName(title, chapterName, page.pageIndex, edited))
            if (copyToClipboard) notifier.success("Copied page $pageNumber")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val verb = if (copyToClipboard) "copy" else "share"
            notifier.error("Couldn't $verb page $pageNumber", subtitle = e.message)
        }
    }

    LaunchedEffect(request) {
        val result = load(page.url)
        val loaded = result.getOrElse { e ->
            if (e is CancellationException) throw e
            notifier.error("Couldn't open page $pageNumber", subtitle = e.message)
            onDone()
            return@LaunchedEffect
        }
        if (request.mode == PageEditMode.Edit) {
            val size = IntSize(loaded.width, loaded.height)
            activeState = editorState?.takeIf { it.imageSize == size }
                ?: PageEditorState(size).also(onEditorStateCreated)
        }
        image = loaded
        when (request.mode) {
            PageEditMode.Edit -> editorVisible.targetState = true
            PageEditMode.SaveOriginal -> Unit
            PageEditMode.ShareOriginal, PageEditMode.CopyOriginal -> {
                share(loaded, edited = false)
                onDone()
            }
        }
    }

    // The editor's exit animation finished
    LaunchedEffect(closing, editorVisible.isIdle, editorVisible.currentState) {
        if (closing && editorVisible.isIdle && !editorVisible.currentState) onDone()
    }

    fun closeEditor() {
        closing = true
        editorVisible.targetState = false
    }

    // Takes every press the scrim or editor leaves, so none reach the reader underneath
    Box(Modifier.fillMaxSize().blockPointerInputBelow()) {
        val loaded = image
        if (loaded == null) {
            // Back / Esc cancel; leaving composition cancels the load
            val loadingFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { loadingFocus.requestFocus() }
            BackHandler { onDone() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .testTag("page_loading")
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.4f))
                    .focusRequester(loadingFocus)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                            onDone()
                            true
                        } else {
                            false
                        }
                    },
            ) { CircularWavyProgressIndicator() }
        } else {
            when (request.mode) {
                PageEditMode.Edit -> {
                    AnimatedVisibility(
                        visibleState = editorVisible,
                        enter = scaleIn(initialScale = 0.85f, transformOrigin = request.origin) + fadeIn(),
                        exit = scaleOut(targetScale = 0.85f, transformOrigin = request.origin) + fadeOut(),
                    ) {
                        val active = activeState ?: return@AnimatedVisibility
                        PageEditor(
                            image = loaded,
                            pageNumber = pageNumber,
                            onSave = { state ->
                                val (ops, crop) = state.prepareExport()
                                pendingSave = PendingSave(ops, crop)
                            },
                            onShare = { state ->
                                val (ops, crop) = state.prepareExport()
                                scope.launch {
                                    val rendered = withContext(Dispatchers.Default) {
                                        renderEdited(loaded, ops, crop, newTextMeasurer(), density)
                                    }
                                    share(rendered, edited = ops.isNotEmpty())
                                }
                            },
                            shareLabel = sharer.shareLabel,
                            onClose = ::closeEditor,
                            state = active,
                        )
                    }

                    pendingSave?.let { save ->
                        // Full-size render, so the sheet's size labels are the saved file's
                        val preview by produceState<ImageBitmap?>(null, save) {
                            value = withContext(Dispatchers.Default) {
                                renderEdited(loaded, save.ops, save.crop, newTextMeasurer(), density)
                            }
                        }
                        preview?.let { rendered ->
                            val edited = save.ops.isNotEmpty()
                            SavePageSheet(
                                preview = rendered,
                                edited = edited,
                                editCount = save.ops.size,
                                suggestedName = pageFileName(title, chapterName, page.pageIndex, edited),
                                encode = { format -> encodePageImage(rendered, format) },
                                onSaved = { fileName ->
                                    notifier.success("Saved $fileName")
                                    pendingSave = null
                                    closeEditor()
                                },
                                onDismiss = { pendingSave = null },
                            )
                        }
                    }
                }

                PageEditMode.SaveOriginal -> SavePageSheet(
                    preview = loaded,
                    edited = false,
                    editCount = 0,
                    suggestedName = pageFileName(title, chapterName, page.pageIndex, edited = false),
                    encode = { format -> encodePageImage(loaded, format) },
                    onSaved = { fileName ->
                        notifier.success("Saved $fileName")
                        onDone()
                    },
                    onDismiss = onDone,
                )

                PageEditMode.ShareOriginal, PageEditMode.CopyOriginal -> Unit
            }
        }
    }
}

/**
 * Stops presses reaching siblings composed beneath. Hit-testing ends at the topmost sibling with a
 * pointer-input node over the point, so the node alone blocks. Never consume here: a Main-pass consume
 * of a move event cancels taps with slight finger movement in the children.
 */
private fun Modifier.blockPointerInputBelow(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent()
    }
}
