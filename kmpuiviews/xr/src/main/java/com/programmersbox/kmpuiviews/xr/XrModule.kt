package com.programmersbox.kmpuiviews.xr

import android.content.Context
import androidx.xr.compose.platform.SpatialConfiguration
import com.programmersbox.kmpuiviews.presentation.settings.appearance.XrSearchItems
import com.programmersbox.sharedtools.SearchRegistryItem
import org.koin.dsl.bind
import org.koin.dsl.module

/** What the phone apps add to Koin for XR headsets. */
val xrModule = module {
    single { XrSearchItems(SpatialConfiguration.hasXrSpatialFeature(get<Context>()), get()) } bind SearchRegistryItem::class
}
