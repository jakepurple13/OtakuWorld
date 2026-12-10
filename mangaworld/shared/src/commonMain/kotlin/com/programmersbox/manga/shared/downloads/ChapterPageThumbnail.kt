package com.programmersbox.manga.shared.downloads

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter

/** A downloaded page shown as a small cropped thumbnail; Android decodes it downsampled. */
@Composable
internal expect fun ChapterPageThumbnail(path: String, colorFilter: ColorFilter?, modifier: Modifier = Modifier)
