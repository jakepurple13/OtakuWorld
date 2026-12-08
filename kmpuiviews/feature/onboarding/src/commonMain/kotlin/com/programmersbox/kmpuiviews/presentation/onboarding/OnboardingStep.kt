package com.programmersbox.kmpuiviews.presentation.onboarding

object OnboardingTags {
    const val Next = "onb_next"
    const val Back = "onb_back"
    const val Skip = "onb_skip"
    const val SkipConfirm = "onb_skip_confirm"
    const val SkipCancel = "onb_skip_cancel"
    const val Progress = "onb_progress"
    const val Hero = "onb_hero"
    const val TwoPane = "onb_two_pane"
    const val SinglePane = "onb_single_pane"
    const val UpdatesOptions = "onb_updates_options"
    fun step(id: String) = "onb_step_$id"
}
