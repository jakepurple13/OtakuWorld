package com.programmersbox.manga.shared.pageeditor

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
actual fun rememberPageImageSharer(): PageImageSharer {
    val context = LocalContext.current.applicationContext
    return remember(context) { AndroidPageImageSharer(context) }
}

private class AndroidPageImageSharer(private val context: Context) : PageImageSharer {
    override val shareLabel: String = "Share"

    override suspend fun share(image: ImageBitmap, fileName: String) {
        val file = withContext(Dispatchers.Default) {
            val bytes = encodePageImage(image, PageImageFormat.Png)
            val dir = File(context.filesDir, "shared_pages").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            File(dir, "$fileName.png").also { it.writeBytes(bytes) }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = PageImageFormat.Png.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, null).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
