package com.programmersbox.anime.shared.onboarding

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.SportsMartialArts
import com.programmersbox.kmpuiviews.utils.GenreCard
import com.programmersbox.kmpuiviews.utils.OnboardingAppConfig

/** AnimeWorld's onboarding words and genres on every platform. */
val animeOnboardingConfig = OnboardingAppConfig(
    genres = listOf(
        GenreCard("Action", Icons.Default.SportsMartialArts, 20f),
        GenreCard("Romance", Icons.Default.Favorite, 340f),
        GenreCard("Sci-fi", Icons.Default.RocketLaunch, 200f),
        GenreCard("Slice of life", Icons.Default.LocalCafe, 90f),
        GenreCard("Fantasy", Icons.Default.AutoAwesome, 280f),
    ),
    startLabel = "Start watching",
    updateNoun = "episode",
    appStepTab = "Player",
)
