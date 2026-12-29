package com.programmersbox.kmpuiviews.presentation.tips

import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.utils.Tip
import com.programmersbox.kmpuiviews.utils.TipGesture
import com.programmersbox.kmpuiviews.utils.buildTips

/** Tips that apply to every app, for the gestures [features] has. */
fun sharedTips(features: PlatformFeatures = platformFeatures): List<Tip> = buildTips {
    tip(
        title = "Hold a cover",
        description = "Opens quick options: favorite, add to lists or share. Works on Browse, Search, Favorites and Lists.",
        gesture = TipGesture.Hold,
        demo = { HoldCoverDemo(it) },
    )
    tip(
        title = "Swipe a chapter",
        description = "Runs your chapter swipe actions on the details screen.",
        gesture = TipGesture.Swipe,
        demo = { SwipeChapterDemo(it) },
    )
    if (features.translation) {
        tip(
            title = "Hold a description",
            description = "Translates it.",
            gesture = TipGesture.Hold,
        )
    }
    tip(
        title = "Hold a title",
        description = "Copies it.",
        gesture = TipGesture.Hold,
    )
    tip(
        title = "Hold a source chip",
        description = "Shows favorites from only that source.",
        gesture = TipGesture.Hold,
    )
    tip(
        title = "Hold an item in a list",
        description = "Selects it so you can act on several items at once.",
        gesture = TipGesture.Hold,
    )
    tip(
        title = "Swipe history or notifications",
        description = if (features.chapterNotifications) {
            "Swipe a row to delete it. Swipe a saved notification right to set a reminder."
        } else {
            "Swipe a row to delete it."
        },
        gesture = TipGesture.Swipe,
    )
}
