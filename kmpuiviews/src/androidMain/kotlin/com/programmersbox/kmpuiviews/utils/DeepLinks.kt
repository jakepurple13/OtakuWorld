package com.programmersbox.kmpuiviews.utils

import com.programmersbox.kmpuiviews.DeepLinkRoute
import com.programmersbox.kmpuiviews.PlatformGenericInfo
import com.programmersbox.kmpuiviews.presentation.Screen

class DeepLinks(
    genericInfo: PlatformGenericInfo,
) {
    val details by lazy {
        DeepLinkRoute(
            serializer = Screen.DetailsScreen.Details.serializer(),
            schemeAndHost = genericInfo.deepLinkUri
        )
    }

    val notification by lazy {
        DeepLinkRoute(
            serializer = Screen.NotificationScreen.serializer(),
            schemeAndHost = genericInfo.deepLinkUri
        )
    }

    val settings by lazy {
        DeepLinkRoute(
            serializer = Screen.Settings.serializer(),
            schemeAndHost = genericInfo.deepLinkUri
        )
    }

    val updateCheckErrors by lazy {
        DeepLinkRoute(
            serializer = Screen.UpdateCheckErrors.serializer(),
            schemeAndHost = genericInfo.deepLinkUri
        )
    }

    val appUpdate by lazy {
        DeepLinkRoute(
            serializer = Screen.AppUpdate.serializer(),
            schemeAndHost = genericInfo.deepLinkUri
        )
    }

    val dailyOverview by lazy {
        DeepLinkRoute(
            serializer = Screen.DailyOverview.serializer(),
            schemeAndHost = genericInfo.deepLinkUri
        )
    }

    val deepLinkMatching = listOf(
        details.toMatcher(),
        notification.toMatcher(),
        settings.toMatcher(),
        updateCheckErrors.toMatcher(),
        dailyOverview.toMatcher(),
        appUpdate.toMatcher(),
    )
}