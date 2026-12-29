package com.programmersbox.novel.ios

import androidx.compose.runtime.Composable
import com.programmersbox.kmpuiviews.PlatformGenericInfo
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.novel.shared.ChapterHolder
import com.programmersbox.novel.shared.GenericSharedNovel

class GenericNovelIos(
    chapterHolder: ChapterHolder,
) : GenericSharedNovel(chapterHolder = chapterHolder), PlatformGenericInfo {

    override val apkString: AppUpdate.AppUpdates.() -> String? = { "" }

    @Composable
    override fun ProfileIcon(): String = ""
}
