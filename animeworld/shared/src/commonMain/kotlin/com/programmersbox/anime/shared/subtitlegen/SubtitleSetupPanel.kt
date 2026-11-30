package com.programmersbox.anime.shared.subtitlegen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The install button's label: null when nothing missing can be installed by the app, "Install
 * everything" when every missing tool can be, else "Install N of M".
 */
fun setupButtonLabel(tools: List<ToolStatus>): String? {
    val missing = tools.filter { it.state !is ToolState.Ready }
    val installable = missing.count { it.method !is InstallMethod.Manual }
    return when (installable) {
        0 -> null
        missing.size -> "Install everything"
        else -> "Install $installable of ${missing.size}"
    }
}

private val SetupTool.description: String
    get() = when (this) {
        SetupTool.Ffmpeg -> "Reads the audio track"
        SetupTool.WhisperCli -> "Turns speech into text"
        SetupTool.Model -> "Speech model"
    }

private val ToolStatus.isManual: Boolean get() = state !is ToolState.Ready && method is InstallMethod.Manual

/** The tools subtitle generation needs, with an install button, or a step-by-step guide to install them by hand. */
@Composable
fun SubtitleSetupPanel(
    tools: List<ToolStatus>,
    os: GuideOs,
    onInstallAll: () -> Unit,
    onRecheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showGuide by remember { mutableStateOf(false) }
    AnimatedContent(
        targetState = showGuide,
        transitionSpec = {
            val direction = if (targetState) 1 else -1
            (slideInHorizontally { direction * it / 4 } + fadeIn()) togetherWith
                (slideOutHorizontally { -direction * it / 4 } + fadeOut())
        },
        label = "subtitleSetup",
        modifier = modifier.fillMaxWidth()
    ) { guide ->
        if (guide) {
            InstallGuide(
                tools = tools,
                initialOs = os,
                onBack = { showGuide = false },
                onRecheck = onRecheck
            )
        } else {
            SetupChecklist(
                tools = tools,
                onInstallAll = onInstallAll,
                onShowGuide = { showGuide = true }
            )
        }
    }
}

@Composable
private fun SetupChecklist(
    tools: List<ToolStatus>,
    onInstallAll: () -> Unit,
    onShowGuide: () -> Unit,
) {
    val missing = tools.count { it.state !is ToolState.Ready }
    if (missing == 0) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("✓ Ready to generate subtitles", style = MaterialTheme.typography.titleSmall)
                Text("Everything is installed", style = MaterialTheme.typography.bodySmall)
            }
        }
        return
    }

    SetupCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp)
        ) {
            Text("Set up subtitle generation", style = MaterialTheme.typography.titleSmall)
            Text(
                "$missing of ${tools.size} missing",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ToolRows(tools, onHowTo = onShowGuide)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
        ) {
            TextButton(onClick = onShowGuide) { Text("Show me how instead") }
            setupButtonLabel(tools)?.let { label ->
                val installing = tools.any { it.state is ToolState.Installing }
                Button(onClick = onInstallAll, enabled = !installing) {
                    Text(if (installing) "Installing…" else label)
                }
            }
        }
    }
}

@Composable
private fun InstallGuide(
    tools: List<ToolStatus>,
    initialOs: GuideOs,
    onBack: () -> Unit,
    onRecheck: () -> Unit,
) {
    var os by remember(initialOs) { mutableStateOf(initialOs) }
    var copied by remember(os) { mutableStateOf<Int?>(null) }
    // LocalClipboard needs a platform ClipEntry to write text; the old manager does it from common code.
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SecondaryTabRow(selectedTabIndex = os.ordinal) {
            GuideOs.entries.forEach { entry ->
                Tab(
                    selected = entry == os,
                    onClick = { os = entry },
                    text = { Text(entry.label) }
                )
            }
        }

        installGuide(os).forEachIndexed { index, step ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${index + 1}. ${step.text}", style = MaterialTheme.typography.bodyMedium)
                step.command?.let { command ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 12.dp)
                        ) {
                            Text(
                                command,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                softWrap = false,
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(rememberScrollState())
                            )
                            TextButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(command))
                                    copied = index
                                }
                            ) { Text(if (copied == index) "Copied" else "Copy") }
                        }
                    }
                }
            }
        }

        // Already on the guide, so "How to install" has nowhere else to go.
        SetupCard { ToolRows(tools, onHowTo = null) }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            TextButton(onClick = onBack) { Text("← Install from the app") }
            FilledTonalButton(onClick = onRecheck) { Text("Check again") }
        }
        TextButton(onClick = { uriHandler.openUri(SUBTITLE_SETUP_DOCS_URL) }) { Text("Full guide") }
    }
}

@Composable
private fun SetupCard(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) { content() }
    }
}

@Composable
private fun ToolRows(tools: List<ToolStatus>, onHowTo: (() -> Unit)?) {
    tools.forEachIndexed { index, status ->
        if (index > 0) HorizontalDivider()
        ToolRow(status, onHowTo)
    }
}

/** [onHowTo] null hides the "How to install" button. */
@Composable
private fun ToolRow(status: ToolStatus, onHowTo: (() -> Unit)?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        StatusDot(status)
        Column(modifier = Modifier.weight(1f)) {
            Text(status.name, style = MaterialTheme.typography.bodyMedium)
            val state = status.state
            Text(
                when (state) {
                    is ToolState.Ready -> "${status.tool.description} · ready"
                    is ToolState.Installing -> state.fraction
                        ?.let { "Downloading · ${(it.coerceIn(0f, 1f) * 100).toInt()}%" }
                        ?: (status.method as? InstallMethod.Homebrew)?.let { "Running brew install ${it.formula}…" }
                        ?: "Installing…"

                    is ToolState.Failed -> state.message
                    ToolState.Missing -> if (status.isManual) {
                        "${status.tool.description} · the app can't install this here"
                    } else {
                        status.tool.description
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (state is ToolState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        when {
            status.state is ToolState.Ready -> Unit
            status.isManual -> if (onHowTo != null) TextButton(onClick = onHowTo) { Text("How to install") }
            else -> Text(
                when (val method = status.method) {
                    is InstallMethod.Download -> method.sizeLabel
                    is InstallMethod.Homebrew -> "Homebrew"
                    InstallMethod.Manual -> ""
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatusDot(status: ToolStatus) {
    val modifier = Modifier.size(20.dp)
    when (val state = status.state) {
        is ToolState.Ready -> Box(
            contentAlignment = Alignment.Center,
            modifier = modifier.background(MaterialTheme.colorScheme.primary, CircleShape)
        ) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(14.dp)
            )
        }

        is ToolState.Installing -> state.fraction
            ?.let { CircularProgressIndicator(progress = { it }, modifier = modifier, strokeWidth = 2.dp) }
            ?: CircularProgressIndicator(modifier = modifier, strokeWidth = 2.dp)

        else -> if (status.isManual) {
            val color = MaterialTheme.colorScheme.outline
            Box(
                modifier.drawBehind {
                    val width = 2.dp.toPx()
                    drawCircle(
                        color = color,
                        radius = (size.minDimension - width) / 2,
                        style = Stroke(width = width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                    )
                }
            )
        } else {
            val color = if (state is ToolState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
            Box(modifier.border(2.dp, color, CircleShape))
        }
    }
}
