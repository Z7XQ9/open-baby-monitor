package io.github.z7xq9.openbabymonitor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun FullScreenToggle(expanded: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(24.dp),
        color = Color.Black.copy(alpha = 0.42f), contentColor = Color(0xFFE0EEE7)) {
        IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(if (expanded) R.drawable.ui_fullscreen_exit else R.drawable.ui_fullscreen),
                stringResource(if (expanded) R.string.fullscreen_exit else R.string.fullscreen_enter),
                Modifier.size(24.dp))
        }
    }
}

/** Local framing preview. No camera or audio hardware is opened by this UI. */
@Composable
internal fun FullScreenCamera(
    spectrum: List<Float>?,
    cameraStatus: Int,
    torchPreview: Boolean,
    cameraControls: @Composable () -> Unit,
    viewerCount: Int,
    viewersExpanded: Boolean,
    onToggleViewers: () -> Unit,
    viewers: @Composable () -> Unit,
    modeControl: @Composable () -> Unit,
    onExit: () -> Unit
) {
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF85D8B9), onPrimary = Color(0xFF103C31),
        surface = Color(0xFF151719), onSurface = Color(0xFFE0EEE7),
        surfaceVariant = Color(0xFF252E2B), onSurfaceVariant = Color(0xFFC4D8CF)
    )) {
        Box(Modifier.fillMaxSize()) {
            CameraPreview(
                modifier = Modifier.fillMaxSize(),
                audioOverlay = false,
                audioSpectrum = spectrum,
                cameraStatus = cameraStatus,
                torchPreview = torchPreview,
                edgeToEdge = true
            )
            Column(
                Modifier.fillMaxSize().padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    FullScreenToggle(expanded = true, onClick = onExit)
                    Spacer(Modifier.weight(1f))
                    FilledTonalButton(
                        onClick = onToggleViewers,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.48f),
                            contentColor = Color.White
                        )
                    ) {
                        Text(stringResource(R.string.fullscreen_viewers, viewerCount),
                            textAlign = TextAlign.Center)
                        Spacer(Modifier.width(6.dp))
                        Text(if (viewersExpanded) "▴" else "▾")
                    }
                    Spacer(Modifier.weight(1f))
                    Surface(shape = RoundedCornerShape(24.dp), color = Color.Black.copy(alpha = 0.35f)) {
                        Row { cameraControls() }
                    }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val panelWidth = minOf(maxWidth, 360.dp)
                    // Allow the list to grow naturally, limited only by the
                    // space between the top controls and bottom controls.
                    val panelHeight = maxHeight
                    FullScreenViewerPanel(
                        visible = viewersExpanded,
                        modifier = Modifier.align(Alignment.Center),
                        panelSize = Modifier.width(panelWidth).heightIn(max = panelHeight),
                        content = viewers
                    )
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val wide = maxWidth >= 520.dp
                    if (wide) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) { FullScreenSpectrum(spectrum) }
                            Box(Modifier.weight(1f)) { modeControl() }
                        }
                    } else {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FullScreenSpectrum(spectrum)
                            modeControl()
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FullScreenSpectrum(spectrum: List<Float>?) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(percent = 50),
        color = Color.Black.copy(alpha = 0.35f),
        contentColor = Color(0xFFE0EEE7)
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(if (spectrum == null) R.string.audio_inactive else R.string.audio_test_label),
                style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
            AudioMeterDots(spectrum = spectrum, color = Color(0xFFC4D8CF).copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth().height(24.dp))
        }
    }
}

// Keep the animation outside ColumnScope/BoxWithConstraintsScope so Kotlin
// resolves the standalone AnimatedVisibility overload, not the Column extension.
@Composable
private fun FullScreenViewerPanel(
    visible: Boolean,
    modifier: Modifier,
    panelSize: Modifier,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Box(panelSize) { content() }
    }
}
