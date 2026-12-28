package com.programmersbox.animeworldtv.onboarding

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SettingsRows

/** A step with [rows], which say that they were pressed. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal class TestStep(
    private val step: OnboardingStep,
    override val text: String = "About ${step.name}",
    private val rows: () -> List<String> = { listOf("${step.name} 1", "${step.name} 2") },
    private val onClick: (String) -> Unit = {},
) : StepContent {
    override val title = "Step ${step.name}"
    override val icon = Icons.Default.Star
    override val shape = if (step.ordinal % 2 == 0) MaterialShapes.Circle else MaterialShapes.Square

    @Composable
    override fun Rows(modifier: Modifier) = SettingsRows(rows().map { OpenRow(it, it) { onClick(it) } }, modifier)
}

/** Every step but the last page, which summarizes them. */
internal val AllSteps = OnboardingStep.entries - OnboardingStep.Done

internal fun testSteps(onClick: (String) -> Unit = {}): Map<OnboardingStep, StepContent> = AllSteps.associateWith { TestStep(it, onClick = onClick) }
