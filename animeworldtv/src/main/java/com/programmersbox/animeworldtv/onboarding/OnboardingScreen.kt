package com.programmersbox.animeworldtv.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.graphics.shapes.RoundedPolygon
import org.koin.compose.koinInject

/** What a step shows. A step that isn't in [OnboardingSteps] is left out. */
internal interface StepContent {
    val title: String
    val text: String
    val icon: ImageVector

    /** Behind [icon]. The one of the last step turns into it. */
    val shape: RoundedPolygon

    /** `SettingsRows`, with [modifier] for where they are. Their panels cover the whole page. */
    @Composable
    fun Rows(modifier: Modifier)

    /**
     * What Next does. For a step that has a question of its own first.
     *
     * @param next goes on. It does nothing once the user has left the step, so an answer may come late.
     */
    @Composable
    fun onNext(next: () -> Unit): () -> Unit = next
}

internal val OnboardingSteps: Map<OnboardingStep, StepContent> = mapOf(
    OnboardingStep.Look to LookStep,
    OnboardingStep.Sources to SourcesStep,
    OnboardingStep.Player to PlayerStep,
    OnboardingStep.Data to DataStep,
    OnboardingStep.Updates to UpdatesStep,
    OnboardingStep.Tips to TipsStep,
)

/** The page behind [OnboardingKey]. */
@Composable
internal fun OnboardingScreen(onboarding: TvOnboarding = koinInject(), contents: Map<OnboardingStep, StepContent> = OnboardingSteps) {
    val step by onboarding.step.collectAsState()
    val way by onboarding.way.collectAsState()
    OnboardingFrame(
        step = step,
        way = way,
        content = contents.getValue(step),
        // Not the step on screen, which can be one behind
        onNext = { from -> onboarding.isOn(from).also { if (it) onboarding.next() } },
        onBack = onboarding::back,
        onSkip = onboarding::skip,
        isEnding = onboarding::isEnding,
    )
}
