package com.programmersbox.animeworldtv.extensions

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.RenderVectorGroup
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import com.programmersbox.kmpuiviews.utils.composables.imageloaders.ImageLoaderChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

private val IconSize = 24.dp

/** An update can bring another icon. */
internal data class AppId(val packageName: String, val version: String)

/** The icon of an installed app. [image] is null if it has none, or if the extension isn't an app. */
internal class AppIcon(val image: ImageBitmap?)

/** Keeps the icons of installed extensions while their page is open, no larger than they are drawn. */
internal class AppIcons(private val context: Context) {
    private val loaded = ConcurrentHashMap<AppId, AppIcon>()

    /** Null until it was loaded. */
    operator fun get(id: AppId): AppIcon? = loaded[id]

    suspend fun load(id: AppId, pixels: Int): AppIcon = loaded[id] ?: withContext(Dispatchers.IO) {
        val image = runCatching {
            val packages = context.packageManager
            // Android has a picture of its own for an app without one
            if (packages.getApplicationInfo(id.packageName, 0).icon == 0) return@runCatching null
            packages.getApplicationIcon(id.packageName).toBitmap(pixels, pixels).asImageBitmap()
        }.getOrNull()
        AppIcon(image).also { loaded[id] = it }
    }
}

/** @param iconUrl for an extension that isn't an app with an icon */
@Composable
internal fun InstalledIcon(id: AppId, iconUrl: String, icons: AppIcons) {
    val pixels = with(LocalDensity.current) { IconSize.roundToPx() }
    val icon by produceState(icons[id], icons, id, pixels) { value = icons.load(id, pixels) }
    val image = icon?.image
    when {
        icon == null -> Spacer(Modifier.size(IconSize))
        image != null -> Image(image, contentDescription = null, modifier = Modifier.size(IconSize))
        else -> ExtensionIcon(iconUrl)
    }
}

/** Has a size of its own, because the image is loaded no larger than it is drawn. */
@Composable
internal fun ExtensionIcon(url: String) {
    val icon = Icons.Default.Extension
    // An image has no color of its own to give it
    val placeHolder = rememberVectorPainter(
        icon.defaultWidth, icon.defaultHeight, icon.viewportWidth, icon.viewportHeight, icon.name, LocalContentColor.current, autoMirror = false,
    ) { _, _ -> RenderVectorGroup(icon.root) }
    val size = Modifier.size(IconSize)
    if (url.isBlank()) {
        Icon(icon, contentDescription = null, modifier = size)
    } else {
        ImageLoaderChoice(url, name = "", placeHolder = { placeHolder }, contentScale = ContentScale.Fit, modifier = size)
    }
}
