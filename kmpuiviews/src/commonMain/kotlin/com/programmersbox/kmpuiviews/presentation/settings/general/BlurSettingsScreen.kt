package com.programmersbox.kmpuiviews.presentation.settings.general

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.datastore.BlurKind
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeBlurOptionsInfo
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeOptionsInfo
import com.programmersbox.kmpuiviews.presentation.components.blurkind.hazeBlurOptions
import com.programmersbox.kmpuiviews.presentation.components.blurkind.hazeGlassOptions
import com.programmersbox.kmpuiviews.presentation.components.blurkind.rememberBlurKindState
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.BlurKindCarousel
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.BlurPreviewStage
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.HazeBlurSection
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.HazeGlassSection
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.LiquidGlassSection
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.LiquidGlassValues
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.NativeBlurSection
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.NativeBlurValues
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.ShowBlurHero
import com.programmersbox.sharedcomponents.components.HideNavBarFromTransitionStart
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlurSettingsScreen(
    dataStore: NewSettingsHandling = koinInject(),
) {
    HideNavBarFromTransitionStart()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    var showBlur by dataStore.rememberShowBlur()
    var blurKind by dataStore.rememberBlurKind()
    var useProgressive by dataStore.rememberUseProgressive()

    var nativeProgressive by dataStore.rememberNativeBlurProgressive()
    var nativeRadius by dataStore.rememberNativeBlurRadius()
    var nativeFade by dataStore.rememberNativeBlurFade()
    var nativeTint by dataStore.rememberNativeBlurTint()

    var liquidBlur by dataStore.rememberLiquidGlassBlurAmount()
    var liquidHeight by dataStore.rememberLiquidGlassRefractionHeight()
    var liquidStrength by dataStore.rememberLiquidGlassRefractionAmount()
    var liquidDepth by dataStore.rememberLiquidGlassDepthEffect()
    var liquidFringe by dataStore.rememberLiquidGlassChromaticAberration()

    val scope = rememberCoroutineScope()
    val hazeBlur by remember { hazeBlurOptions.asFlow() }.collectAsStateWithLifecycle(HazeBlurOptionsInfo())
    val hazeGlass by remember { hazeGlassOptions.asFlow() }.collectAsStateWithLifecycle(HazeOptionsInfo())

    val blurKindState = rememberBlurKindState(dataStore)

    Scaffold(
        topBar = {
            LargeTopAppBar(
                title = { Text("Blur") },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
    ) { padding ->
        BlurSettingsContent(
            showBlur = showBlur,
            onShowBlur = { showBlur = it },
            blurKind = blurKind,
            onBlurKind = { blurKind = it },
            native = NativeBlurValues(nativeProgressive, nativeRadius, nativeFade, nativeTint),
            onNative = {
                if (it.progressive != nativeProgressive) nativeProgressive = it.progressive
                if (it.radius != nativeRadius) nativeRadius = it.radius
                if (it.fade != nativeFade) nativeFade = it.fade
                if (it.tint != nativeTint) nativeTint = it.tint
            },
            haze = hazeBlur,
            onHaze = { scope.launch { hazeBlurOptions.set(it) } },
            progressive = useProgressive,
            onProgressive = { useProgressive = it },
            hazeGlass = hazeGlass,
            onHazeGlass = { scope.launch { hazeGlassOptions.set(it) } },
            liquidGlass = LiquidGlassValues(liquidBlur, liquidHeight, liquidStrength, liquidDepth, liquidFringe),
            onLiquidGlass = {
                if (it.blurAmount != liquidBlur) liquidBlur = it.blurAmount
                if (it.lensHeight != liquidHeight) liquidHeight = it.lensHeight
                if (it.lensStrength != liquidStrength) liquidStrength = it.lensStrength
                if (it.depthEffect != liquidDepth) liquidDepth = it.depthEffect
                if (it.colorFringe != liquidFringe) liquidFringe = it.colorFringe
            },
            preview = { BlurPreviewStage(blurKindState = blurKindState, modifier = it) },
            modifier = Modifier.padding(padding),
        )
    }
}

private fun BlurKind.title() = when (this) {
    BlurKind.Native -> "Native"
    BlurKind.Haze -> "Haze"
    BlurKind.HazeGlass -> "Haze Glass"
    BlurKind.LiquidGlass -> "Liquid Glass"
}

/** Stateless body of the Blur screen. [preview] draws the pinned preview with the modifier it is given. */
@Composable
fun BlurSettingsContent(
    showBlur: Boolean,
    onShowBlur: (Boolean) -> Unit,
    blurKind: BlurKind,
    onBlurKind: (BlurKind) -> Unit,
    native: NativeBlurValues,
    onNative: (NativeBlurValues) -> Unit,
    haze: HazeBlurOptionsInfo,
    onHaze: (HazeBlurOptionsInfo) -> Unit,
    progressive: Boolean,
    onProgressive: (Boolean) -> Unit,
    hazeGlass: HazeOptionsInfo,
    onHazeGlass: (HazeOptionsInfo) -> Unit,
    liquidGlass: LiquidGlassValues,
    onLiquidGlass: (LiquidGlassValues) -> Unit,
    preview: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    // One flag for every kind; Show blur and Reset all leave it alone.
    var moreExpanded by rememberSaveable { mutableStateOf(false) }
    val toggleMore = { moreExpanded = !moreExpanded }

    val atDefaults = when (blurKind) {
        BlurKind.Native -> native == NativeBlurValues.Default
        BlurKind.Haze -> haze == HazeBlurOptionsInfo() && progressive
        BlurKind.HazeGlass -> hazeGlass == HazeOptionsInfo()
        BlurKind.LiquidGlass -> liquidGlass == LiquidGlassValues.Default
    }
    val resetAll = {
        when (blurKind) {
            BlurKind.Native -> onNative(NativeBlurValues.Default)
            BlurKind.Haze -> {
                onHaze(HazeBlurOptionsInfo())
                onProgressive(true)
            }

            BlurKind.HazeGlass -> onHazeGlass(HazeOptionsInfo())
            BlurKind.LiquidGlass -> onLiquidGlass(LiquidGlassValues.Default)
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier,
    ) {
        item(key = "hero") {
            Box(Modifier.animateItem()) {
                ShowBlurHero(checked = showBlur, onCheckedChange = onShowBlur)
            }
        }

        stickyHeader(key = "preview") {
            Box(
                Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(vertical = 4.dp)
            ) {
                preview(Modifier)
            }
        }

        item(key = "settings") {
            Column(Modifier.animateItem()) {
                AnimatedVisibility(
                    visible = showBlur,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel("Look")
                        BlurKindCarousel(selected = blurKind, onSelect = onBlurKind)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            SectionLabel("${blurKind.title()} settings", Modifier.weight(1f))
                            TextButton(onClick = resetAll, enabled = !atDefaults) { Text("Reset all") }
                        }
                        AnimatedContent(
                            targetState = blurKind,
                            transitionSpec = {
                                (slideInVertically { it / 4 } + fadeIn()) togetherWith fadeOut() using
                                    SizeTransform(clip = false)
                            },
                        ) { kind ->
                            when (kind) {
                                BlurKind.Native -> NativeBlurSection(values = native, onValues = onNative)
                                BlurKind.Haze -> HazeBlurSection(
                                    options = haze,
                                    progressive = progressive,
                                    moreExpanded = moreExpanded,
                                    onOptions = onHaze,
                                    onProgressive = onProgressive,
                                    onToggleMore = toggleMore,
                                )

                                BlurKind.HazeGlass -> HazeGlassSection(
                                    options = hazeGlass,
                                    moreExpanded = moreExpanded,
                                    onOptions = onHazeGlass,
                                    onToggleMore = toggleMore,
                                )

                                BlurKind.LiquidGlass -> LiquidGlassSection(values = liquidGlass, onValues = onLiquidGlass)
                            }
                        }
                    }
                }
                AnimatedVisibility(
                    visible = !showBlur,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Text(
                        "Blur is off. Bars use a solid surface color. Turn it on to choose a look.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 4.dp)
    )
}
