package com.programmersbox.kmpuiviews.presentation.quickactions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import otakuworld.kmpuiviews.generated.resources.qa_filter_hint
import otakuworld.kmpuiviews.generated.resources.qa_footer_hint
import otakuworld.kmpuiviews.generated.resources.qa_shortcuts
import otakuworld.kmpuiviews.generated.resources.qa_no_match
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateUnit
import com.programmersbox.kmpuiviews.motion.DailyOverviewSharedKey
import com.programmersbox.kmpuiviews.presentation.components.QuickActionsSharedKey
import com.programmersbox.kmpuiviews.presentation.components.quickActionsBoundsTransform
import com.programmersbox.kmpuiviews.motion.dailyOverviewBoundsTransform
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.sharedcomponents.notifier.ProgressHandle
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.qa_check_failed
import otakuworld.kmpuiviews.generated.resources.qa_checking
import otakuworld.kmpuiviews.generated.resources.qa_checking_indeterminate
import otakuworld.kmpuiviews.generated.resources.qa_new_updates
import otakuworld.kmpuiviews.generated.resources.qa_no_updates
import otakuworld.kmpuiviews.generated.resources.qa_sources_failed
import otakuworld.kmpuiviews.generated.resources.qa_view
import otakuworld.kmpuiviews.generated.resources.qa_waiting_to_start

private val CardShape = RoundedCornerShape(26.dp)
private val DailyOverviewRowShape = RoundedCornerShape(16.dp)

/**
 * Root overlay for quick actions: scrim, the card (grown from the bolt, or centered when opened
 * from the keyboard) and sends update-check banners. Place it last inside the root
 * [SharedTransitionScope] so the card shares bounds with [QuickActionsBolt].
 */
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalComposeUiApi::class)
@Composable
fun SharedTransitionScope.QuickActionsOverlay() {
    val controller = koinInject<QuickActionsController>()
    val vm = koinViewModel<QuickActionsViewModel>()
    val open by controller.open.collectAsStateWithLifecycle()
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val actions by vm.visibleActions.collectAsStateWithLifecycle()
    val unit = koinInject<KmpGenericInfo>().updateUnit
    val compact = LocalWindowSizeClass.current.widthSizeClass == WindowWidthSizeClass.Compact
    val cardWidth = if (compact) Modifier.fillMaxWidth() else Modifier.widthIn(max = 480.dp).fillMaxWidth()

    // Composed only while open so it registers after the nav's own handler and wins over it;
    // an always-composed handler loses to NavDisplay once the back stack changes.
    if (open != null) BackHandler { controller.close() }

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = open != null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.4f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = controller::close,
                    )
            )
        }

        // No fade of its own: sharedBounds' enter/exit drive the crossfade with the bolt, so the
        // container stays solid while it grows
        AnimatedVisibility(
            visible = open == OpenOrigin.Bolt,
            enter = EnterTransition.None,
            exit = ExitTransition.None,
            modifier = Modifier
                .align(Alignment.TopEnd)
                // Horizontal system bars too: in landscape the nav bar sits at the side
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(8.dp)
                .then(cardWidth),
        ) {
            QuickActionsCard(
                state = uiState,
                actions = actions,
                unit = unit,
                controller = controller,
                onAction = vm::run,
                sharedScope = this@QuickActionsOverlay,
                modifier = Modifier.sharedBounds(
                    sharedContentState = rememberSharedContentState(QuickActionsSharedKey),
                    animatedVisibilityScope = this@AnimatedVisibility,
                    enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    boundsTransform = quickActionsBoundsTransform(opening = open != null, MaterialTheme.motionScheme),
                    resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                    clipInOverlayDuringTransition = OverlayClip(CardShape),
                ),
            )
        }

        AnimatedVisibility(
            visible = open == OpenOrigin.Keyboard,
            enter = scaleIn(initialScale = 0.94f) + fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(8.dp)
                .then(cardWidth),
        ) {
            // Opened from the keyboard: focus the first row so the card is usable without a pointer
            // (desktop focuses the filter field instead)
            val firstRow = remember { FocusRequester() }
            if (!quickActionsDesktopExtras) LaunchedEffect(Unit) { firstRow.requestFocus() }
            QuickActionsCard(
                state = uiState,
                actions = actions,
                unit = unit,
                controller = controller,
                onAction = vm::run,
                sharedScope = this@QuickActionsOverlay,
                firstRowFocusRequester = firstRow,
            )
        }

        QuickActionsBanners(
            state = uiState,
            onView = vm::openErrors,
            onResultDismissed = vm::dismissResult,
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun AnimatedVisibilityScope.QuickActionsCard(
    state: QuickActionsUiState,
    actions: List<QuickAction>,
    unit: UpdateUnit,
    controller: QuickActionsController,
    onAction: (QuickAction) -> Unit,
    sharedScope: SharedTransitionScope,
    modifier: Modifier = Modifier,
    firstRowFocusRequester: FocusRequester? = null,
) {
    // The Daily overview row grows into the overview screen, which shares this key on its root
    val dailyOverviewBounds = with(sharedScope) {
        Modifier.sharedBounds(
            sharedContentState = rememberSharedContentState(DailyOverviewSharedKey),
            animatedVisibilityScope = this@QuickActionsCard,
            boundsTransform = dailyOverviewBoundsTransform,
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            // Its own clip: the card's clip would cut the row off while the card shrinks away
            clipInOverlayDuringTransition = OverlayClip(DailyOverviewRowShape),
        )
    }
    val rowModifier: (QuickAction) -> Modifier = { if (it == QuickAction.DailyOverview) dailyOverviewBounds else Modifier }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = CardShape,
        modifier = modifier,
    ) {
        // Rows appear once the card is mostly open, and leave before it shrinks away
        val contentModifier = Modifier
            .animateEnterExit(
                // Delay so the rows appear once the card has mostly grown
                enter = fadeIn(tween(delayMillis = 150)),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            )
            .padding(8.dp)
        // Only the rows scroll, so the header (and filter) stay put; keeps the last row reachable
        // at large font scales in landscape
        val rowsScrollState = rememberScrollState()
        if (quickActionsDesktopExtras) {
            // Reset on every open: the card is only composed while open
            var query by remember { mutableStateOf("") }
            var selectedIndex by remember { mutableIntStateOf(0) }
            val texts = actions.associateWith { action ->
                val spec = action.rowSpec(state, unit)
                spec.title + " " + spec.supporting
            }
            val filtered = filterQuickActions(query, texts, actions)
            val index = moveSelection(selectedIndex, 0, filtered.size)
            val fieldFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { fieldFocus.requestFocus() }
            Column(contentModifier) {
                TextField(
                    value = query,
                    onValueChange = {
                        query = it
                        selectedIndex = 0
                    },
                    singleLine = true,
                    placeholder = { Text(stringResource(Res.string.qa_filter_hint)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    shape = RoundedCornerShape(50),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(fieldFocus)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionDown -> {
                                    selectedIndex = moveSelection(index, 1, filtered.size)
                                    true
                                }

                                Key.DirectionUp -> {
                                    selectedIndex = moveSelection(index, -1, filtered.size)
                                    true
                                }

                                Key.Enter, Key.NumPadEnter -> {
                                    filtered.getOrNull(index)?.let(onAction)
                                    true
                                }

                                else -> false
                            }
                        },
                )
                Spacer(Modifier.height(8.dp))
                if (filtered.isEmpty()) {
                    Text(
                        text = stringResource(Res.string.qa_no_match, query.trim()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    QuickActionsList(
                        state = state,
                        onAction = onAction,
                        actions = filtered,
                        showGroupLabels = query.isBlank(),
                        selected = filtered[index],
                        rowsScrollState = rowsScrollState,
                        unit = unit,
                        rowModifier = rowModifier,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.qa_footer_hint, runKeyLabel),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = controller::openShortcuts) {
                        Text(stringResource(Res.string.qa_shortcuts))
                        Spacer(Modifier.width(8.dp))
                        KeyCap(shortcutsListKeyLabel)
                    }
                }
            }
        } else {
            QuickActionsList(
                state = state,
                onAction = onAction,
                firstRowFocusRequester = firstRowFocusRequester,
                rowsScrollState = rowsScrollState,
                actions = actions,
                unit = unit,
                rowModifier = rowModifier,
                modifier = contentModifier,
            )
        }
    }
}

@Composable
private fun QuickActionsBanners(
    state: QuickActionsUiState,
    onView: () -> Unit,
    onResultDismissed: () -> Unit,
) {
    val notifier = koinInject<InAppNotifier>()
    val checkState = state.checkState
    val userRequested = state.userRequested
    var handle by remember { mutableStateOf<ProgressHandle?>(null) }
    // handle is snapshot state, so reading it in onDispose is always current
    DisposableEffect(Unit) { onDispose { handle?.dismiss() } }

    // Keyed on the phase, not the state: progress ticks update the running banner in place.
    val phase: Any = when (checkState) {
        is ManualCheckState.Finished -> checkState
        else -> checkState::class
    }
    LaunchedEffect(phase, userRequested) {
        when (checkState) {
            ManualCheckState.Idle -> {
                handle?.dismiss()
                handle = null
            }
            // Scheduled checks spin the bolt but never raise a banner
            is ManualCheckState.Running -> if (userRequested && handle == null) {
                handle = notifier.progress(getString(Res.string.qa_checking_indeterminate))
            }
            is ManualCheckState.Finished -> {
                val onViewAction: suspend () -> Unit = { onView() }
                // Resolve strings before taking the handle: a cancellation in between would orphan it
                val outcome = checkState.outcome
                val title = when (outcome) {
                    is CheckOutcome.Updates -> getString(Res.string.qa_new_updates, outcome.count)
                    CheckOutcome.NoUpdates -> getString(Res.string.qa_no_updates)
                    CheckOutcome.SourcesFailed -> getString(Res.string.qa_sources_failed)
                    // No report was written, so there is nothing to view
                    CheckOutcome.CheckFailed -> getString(Res.string.qa_check_failed)
                }
                val view = if (outcome == CheckOutcome.SourcesFailed) getString(Res.string.qa_view) else null
                val progress = handle
                handle = null
                when (outcome) {
                    is CheckOutcome.Updates ->
                        if (progress != null) progress.success(title) else notifier.success(title)

                    CheckOutcome.NoUpdates ->
                        if (progress != null) progress.info(title) else notifier.info(title)

                    CheckOutcome.SourcesFailed ->
                        if (progress != null) progress.error(title, action = view, onAction = onViewAction)
                        else notifier.error(title, action = view, onAction = onViewAction)

                    CheckOutcome.CheckFailed ->
                        if (progress != null) progress.error(title) else notifier.error(title)
                }
                onResultDismissed()
            }
        }
    }

    val running = checkState as? ManualCheckState.Running
    val checked = running?.checked
    val total = running?.total
    val waiting = running?.waitingToStart == true
    val title = when {
        waiting -> stringResource(Res.string.qa_waiting_to_start)
        checked != null && total != null && total > 0 -> stringResource(Res.string.qa_checking, checked, total)
        else -> stringResource(Res.string.qa_checking_indeterminate)
    }
    LaunchedEffect(handle, title, checked, total) {
        val fraction = if (!waiting && checked != null && total != null && total > 0) checked.toFloat() / total else null
        if (running != null) handle?.update(title = title, fraction = fraction)
    }
}
