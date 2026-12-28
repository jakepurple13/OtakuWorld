package com.programmersbox.animeworld

import android.content.Intent
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.mikepenz.iconics.IconicsDrawable
import com.mikepenz.iconics.typeface.library.googlematerial.GoogleMaterial
import com.mikepenz.iconics.utils.icon
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.videoplayer.upscaling.AndroidUpscalingSupport
import com.programmersbox.anime.shared.videos.VideoViewerRoute
import com.programmersbox.kmpuiviews.xr.xrModule
import com.programmersbox.uiviews.OtakuApp
import org.koin.android.ext.android.get
import org.koin.core.module.Module
import org.koin.dsl.module

class AnimeApp : OtakuApp() {
    override val buildModules: Module = module { includes(appModule, xrModule) }

    override fun onCreate() {
        super.onCreate()
        // Probe the GPU in the background now, so opening the first video doesn't wait on EGL.
        AndroidUpscalingSupport.start(this)

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = get<TvLink>().setForeground(true)
            override fun onStop(owner: LifecycleOwner) = get<TvLink>().setForeground(false)
        })
    }

    override fun createFirebaseIds(): FirebaseIds = FirebaseIds(
        documentId = "favoriteShows",
        chaptersId = "episodesWatched",
        collectionId = "animeworld",
        itemId = "showUrl",
        readOrWatchedId = "numEpisodes"
    )

    @RequiresApi(Build.VERSION_CODES.N_MR1)
    override fun shortcuts(): List<ShortcutInfo> = listOf(
        //video viewer
        ShortcutInfo.Builder(this, VideoViewerRoute.toString())
            .setIcon(Icon.createWithBitmap(IconicsDrawable(this).icon(GoogleMaterial.Icon.gmd_video_library).toBitmap()))
            .setShortLabel(getString(R.string.view_videos))
            .setLongLabel(getString(R.string.view_videos))
            .setIntent(Intent(Intent.ACTION_MAIN, Uri.parse(MainActivity.VIEW_VIDEOS), this, MainActivity::class.java))
            .build()
    )

}

class GenericFileProvider : FileProvider()