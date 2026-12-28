package com.programmersbox.animeworldtv.onboarding

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.ConfettiBurst
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.onboardingReducedMotion
import org.koin.compose.koinInject

/** The end of the way, with a line for each step that sets something, also for one that was left out. OK opens the step again. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object DoneStep : StepContent {
    private val lines = listOf(OnboardingStep.Look, OnboardingStep.Sources, OnboardingStep.Player, OnboardingStep.Data, OnboardingStep.Updates)

    override val title = "You're all set"
    override val text = "Here is what is set now. Pick a line to change it, or find all of it in Settings later."
    override val icon = Icons.Default.Check
    override val shape = MaterialShapes.Circle

    @Composable
    override fun Rows(modifier: Modifier) {
        val change = LocalChangeStep.current
        SettingsRows(
            lines.map { step ->
                val content = OnboardingSteps.getValue(step)
                val summary = content.summary()
                OpenRow(
                    key = step.name,
                    title = content.title,
                    detail = summary?.detail,
                    icon = content.icon,
                    value = summary?.text,
                    image = if (summary?.isMissing == true) ({ WarningIcon() }) else null,
                ) { change(step) }
            },
            modifier,
        )
        FirstArrival()
    }
}

@Composable
private fun WarningIcon() = Icon(Icons.Default.Warning, contentDescription = "Something is missing", modifier = Modifier.size(20.dp))

/** Confetti over the whole page. It is only drawn, so focus and an air mouse get to what is under it. */
@Composable
private fun FirstArrival() {
    val onboarding = koinInject<TvOnboarding>()
    var celebrates by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { celebrates = onboarding.celebrate() }
    if (!celebrates || onboardingReducedMotion()) return
    val scheme = MaterialTheme.colorScheme
    val colors = remember(scheme) { listOf(scheme.primary, scheme.secondary, scheme.tertiary) }
    ConfettiBurst(trigger = Unit, colors = colors, modifier = Modifier.semantics { hideFromAccessibility() })
}
