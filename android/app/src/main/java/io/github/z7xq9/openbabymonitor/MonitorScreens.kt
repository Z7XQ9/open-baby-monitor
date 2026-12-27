package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun HomeScreen(onChild: () -> Unit, onParent: () -> Unit, onServer: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.height(8.dp))
        Icon(painterResource(R.drawable.ui_baby), null, Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.welcome), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onChild, modifier = Modifier.fillMaxWidth().heightIn(min = 116.dp),
            shape = RoundedCornerShape(18.dp), contentPadding = PaddingValues(18.dp)) {
            RoleContent(R.drawable.ui_baby, R.string.home_child, R.string.child_subtitle)
        }
        OutlinedButton(onClick = onParent, modifier = Modifier.fillMaxWidth().heightIn(min = 116.dp),
            shape = RoundedCornerShape(18.dp), contentPadding = PaddingValues(18.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) {
            RoleContent(R.drawable.ui_headphones, R.string.parent, R.string.parent_subtitle)
        }
        TextButton(onClick = onServer) {
            Text(stringResource(R.string.settings))
        }
        Text(stringResource(R.string.swipe_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        PrototypeNotice()
    }
}

/** Only the middle page uses this layout; the child and parent pages are unchanged. */
@Composable
internal fun HomeLandscapeScreen(
    onChild: () -> Unit,
    onParent: () -> Unit,
    onServer: () -> Unit,
    onSettings: () -> Unit,
    modeControl: @Composable () -> Unit
) {
    Column(
        Modifier.fillMaxSize().landscapeHomeRoleGesture(
            onChild = onChild, onParent = onParent
        ).padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // The finger moves up toward the child role and down toward the parent.
        TextButton(onClick = onChild, modifier = Modifier.heightIn(min = 40.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) {
            Text(stringResource(R.string.child), style = MaterialTheme.typography.titleSmall)
        }
        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val availableHeight = maxHeight
            val fontScale = LocalDensity.current.fontScale
            val compact = availableHeight < 250.dp
            // Ordinary landscape screens fit without a scroll container.
            // Retain a fallback for unusually small windows, large accessibility
            // fonts, or the space temporarily consumed by an expanded warning.
            val needsScroll = availableHeight < 162.dp || fontScale > 1.25f
            val scrollModifier = if (needsScroll) Modifier.verticalScroll(rememberScrollState()) else Modifier
            Column(
                Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    .then(scrollModifier).padding(horizontal = 4.dp, vertical = if (compact) 0.dp else 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp)
            ) {
                if (compact) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.home_title), style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.welcome), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    Text(stringResource(R.string.home_title), style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.welcome), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = onChild,
                        modifier = Modifier.weight(1f).heightIn(min = if (compact) 76.dp else 100.dp),
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(if (compact) 6.dp else 10.dp)) {
                        RoleContent(R.drawable.ui_baby, R.string.home_child, R.string.child_subtitle, compact)
                    }
                    OutlinedButton(onClick = onParent,
                        modifier = Modifier.weight(1f).heightIn(min = if (compact) 76.dp else 100.dp),
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(if (compact) 6.dp else 10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) {
                        RoleContent(R.drawable.ui_headphones, R.string.parent, R.string.parent_subtitle, compact)
                    }
                }
                if (compact) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center) {
                        TextButton(onClick = onServer, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                            Text(stringResource(R.string.settings), style = MaterialTheme.typography.labelMedium)
                        }
                        Text(stringResource(R.string.swipe_hint_landscape), modifier = Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                    Text(stringResource(R.string.not_ready), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth())
                } else {
                    TextButton(onClick = onServer, contentPadding = PaddingValues(4.dp)) {
                        Text(stringResource(R.string.settings))
                    }
                    Text(stringResource(R.string.swipe_hint_landscape), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    PrototypeNotice()
                }
            }
        }
        modeControl()
        Box(Modifier.fillMaxWidth().height(60.dp)) {
            TextButton(onClick = onParent,
                modifier = Modifier.align(Alignment.Center),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) {
                Text(stringResource(R.string.parent), style = MaterialTheme.typography.titleSmall)
            }
            MonitorDock(position = 1f, onSettings = onSettings,
                modifier = Modifier.align(Alignment.CenterEnd).width(60.dp), compact = true)
        }
    }
}

@Composable
private fun RoleContent(icon: Int, title: Int, subtitle: Int, compact: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 5.dp)) {
        Icon(painterResource(icon), null, Modifier.size(if (compact) 22.dp else 30.dp))
        Text(stringResource(title),
            style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(stringResource(subtitle),
            style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun PrototypeNotice() {
    Text(stringResource(R.string.not_ready), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
}

@Composable
internal fun GlobalSettingsScreen(language: String, includeStream: Boolean, onLanguage: (String) -> Unit, onServer: () -> Unit) {
    Text(stringResource(R.string.global_settings), style = MaterialTheme.typography.headlineSmall)
    if (includeStream) {
        StreamSettingsSection()
        HorizontalDivider()
    }
    Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium)
    listOf("system" to stringResource(R.string.language_system), "cs" to "Čeština", "en" to "English")
        .forEach { (value, label) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = language == value, onClick = { onLanguage(value) })
                TextButton(onClick = { onLanguage(value) }) { Text(label) }
            }
        }
    HorizontalDivider()
    OutlinedButton(onClick = onServer, modifier = Modifier.fillMaxWidth()) {
        Icon(painterResource(R.drawable.ui_settings), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.settings))
    }
    Text(stringResource(R.string.prototype), color = MaterialTheme.colorScheme.onSurfaceVariant)
    PrototypeNotice()
}

@Composable
internal fun MonitorScreen(
    server: String,
    network: DeviceNetwork,
    onNetwork: () -> Unit,
    showLocalNetwork: Boolean = true,
    audioOverlay: Boolean = false,
    audioSpectrum: List<Float>? = null,
    viewers: (@Composable () -> Unit)? = null,
    cameraStatus: Int? = null,
    torchPreview: Boolean = false,
    cameraControls: (@Composable () -> Unit)? = null,
    onFullScreen: (() -> Unit)? = null
) {
    if (showLocalNetwork || cameraControls == null) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (showLocalNetwork) NetworkStatusButton(network, onNetwork, Modifier.weight(1f))
            else Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.remote_battery_unknown), style = MaterialTheme.typography.bodySmall)
        }
    }
    CameraPreview(
        modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f),
        audioOverlay = audioOverlay,
        audioSpectrum = audioSpectrum,
        cameraStatus = cameraStatus,
        torchPreview = torchPreview,
        topCameraControls = cameraControls,
        onFullScreen = onFullScreen
    )
    viewers?.invoke()
    if (!audioOverlay) {
        Text(stringResource(R.string.audio_level), color = MaterialTheme.colorScheme.onSurfaceVariant)
        AudioMeterDots(
            spectrum = audioSpectrum,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.fillMaxWidth().height(38.dp)
        )
        Text(stringResource(if (audioSpectrum == null) R.string.audio_inactive else R.string.audio_test_label), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(server.ifBlank { stringResource(R.string.no_server) },
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    PrototypeNotice()
}

@Composable
internal fun CameraPreview(
    modifier: Modifier,
    audioOverlay: Boolean,
    audioSpectrum: List<Float>?,
    cameraStatus: Int?,
    torchPreview: Boolean,
    toolbarInset: Boolean = false,
    topCameraControls: (@Composable () -> Unit)? = null,
    onFullScreen: (() -> Unit)? = null,
    edgeToEdge: Boolean = false
) {
    Surface(modifier,
        color = Color(0xFF142820), shape = RoundedCornerShape(if (edgeToEdge) 0.dp else 16.dp)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Capture the BoxWithConstraints value before entering ColumnScope.
            val previewHeight = maxHeight
            val compact = (toolbarInset || topCameraControls != null) && previewHeight < 220.dp
            Column(Modifier.fillMaxSize().padding(
                top = if (topCameraControls != null) 52.dp else 0.dp,
                start = if (toolbarInset) 56.dp else 0.dp,
                end = if (toolbarInset) 8.dp else 0.dp,
                bottom = if (audioOverlay) 58.dp else 0.dp
            ), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                if (!compact || previewHeight >= 170.dp) {
                    Icon(painterResource(R.drawable.ui_camera_off), null,
                        Modifier.size(if (compact) 24.dp else 40.dp), tint = Color(0xFFA8C6B8))
                    Spacer(Modifier.height(if (compact) 2.dp else 8.dp))
                }
                Text(stringResource(R.string.camera_inactive), color = Color(0xFFC4D8CF))
                if (cameraStatus != null && (!compact || previewHeight >= 200.dp)) {
                    Spacer(Modifier.height(if (compact) 2.dp else 6.dp))
                    Text(stringResource(cameraStatus), style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFC4D8CF))
                    if (!compact) Text(stringResource(if (torchPreview) R.string.torch_preview_on else R.string.camera_demo_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFC4D8CF), textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp))
                }
            }
            if (onFullScreen != null) {
                FullScreenToggle(
                    expanded = false, onClick = onFullScreen,
                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
                )
            }
            if (topCameraControls != null) {
                val toolbarColors = MaterialTheme.colorScheme.copy(
                    primary = Color(0xFF85D8B9),
                    onSurface = Color(0xFFE0EEE7),
                    onSurfaceVariant = Color(0xFFC4D8CF)
                )
                MaterialTheme(colorScheme = toolbarColors) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                        shape = RoundedCornerShape(24.dp),
                        color = Color.Black.copy(alpha = 0.35f)
                    ) {
                        Row { topCameraControls() }
                    }
                }
            }
            if (audioOverlay) {
                Surface(
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(
                            start = if (toolbarInset) 60.dp else 12.dp,
                            end = 12.dp, top = 8.dp, bottom = 8.dp
                        )
                        .fillMaxWidth(0.82f),
                    shape = RoundedCornerShape(percent = 50),
                    color = Color.Black.copy(alpha = if (toolbarInset) 0.35f else 0.48f),
                    contentColor = Color(0xFFE0EEE7)
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(if (audioSpectrum == null) R.string.audio_inactive else R.string.audio_test_label),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center)
                        AudioMeterDots(spectrum = audioSpectrum, color = Color(0xFFC4D8CF).copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth().height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamSettingsSection() {
    Text(stringResource(R.string.stream_settings), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.stream_future), color = MaterialTheme.colorScheme.onSurfaceVariant)
    listOf(R.string.alert_threshold, R.string.video_quality, R.string.mic_sensitivity,
        R.string.night_mode, R.string.screen_timeout).forEach { item ->
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(item), Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.planned), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
}

// Nineteen display bands, ordered from low to high frequencies.
// Synthetic shape for UI tests only; actual bands will come from PCM analysis.
internal fun demoSpectrum(bass: Float, mid: Float, treble: Float): List<Float> =
    List(19) { band ->
        val x = band / 18f
        val value = if (x <= 0.5f) bass + (mid - bass) * x * 2f
            else mid + (treble - mid) * (x - 0.5f) * 2f
        value.coerceIn(0f, 1f)
    }

/** Each dot grows independently and changes color with its band energy.
 * Null means no samples, not silence. No microphone access in this prototype.
 */
@Composable
internal fun AudioMeterDots(spectrum: List<Float>?, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val green = Color(0xFF29A36A)
        val amber = Color(0xFFE0AE36)
        val red = Color(0xFFDC4848)
        val radius = minOf(2.5.dp.toPx(), size.width / 60f, size.height / 2f)
        for (i in 0 until 19) {
            val value = spectrum?.getOrNull(i)?.coerceIn(0f, 1f)
            val bandColor = when {
                value == null -> color
                value <= 0.5f -> lerp(green, amber, value * 2f)
                else -> lerp(amber, red, (value - 0.5f) * 2f)
            }
            val halfLength = (size.height / 2f - radius).coerceAtLeast(0f) * (value ?: 0f)
            val x = size.width * (i + 0.5f) / 19f
            if (halfLength > 0.1f) {
                drawLine(bandColor, start = Offset(x, size.height / 2f - halfLength),
                    end = Offset(x, size.height / 2f + halfLength),
                    strokeWidth = radius * 2f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            } else {
                drawCircle(bandColor, radius = radius, center = Offset(x, size.height / 2f))
            }
        }
    }
}

@Composable
internal fun DisplayPreferences(
    cameraConfirmation: Boolean,
    onCameraConfirmation: (Boolean) -> Unit
) {
    HorizontalDivider()
    Text(stringResource(R.string.display_preferences), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.camera_confirmation_setting))
            Text(stringResource(R.string.camera_confirmation_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = cameraConfirmation, onCheckedChange = onCameraConfirmation)
    }
}
