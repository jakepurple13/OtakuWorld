package com.programmersbox.kmpuiviews.utils

import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures

/**
 * True when the list asks for a fingerprint, face or PIN on this device. Without biometrics nothing could answer, so a
 * list locked elsewhere works like any other here, while [CustomListItem.useBiometric] is kept for its next export.
 */
fun CustomListItem.isLocked(features: PlatformFeatures = platformFeatures): Boolean = useBiometric && features.biometrics
