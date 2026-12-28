package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// UI-only examples. No remote session or telemetry has been implemented yet.
internal enum class RemoteMonitorSample(val type: Int, val level: Int?, val battery: Int?, val pluggedIn: Boolean?) {
    NONE(R.string.remote_no_data, null, null, null),
    WIFI(R.string.remote_wifi, 4, 82, true),
    MOBILE(R.string.remote_mobile, 2, 27, false)
}

// HTTPS health check only; a reachable server is not an active media session.
internal enum class ParentServerStatus(val label: Int) {
    NOT_CONFIGURED(R.string.parent_server_not_configured),
    CHECKING(R.string.parent_server_checking),
    REACHABLE(R.string.parent_server_reachable),
    UNREACHABLE(R.string.parent_server_unreachable)
}

@Composable
private fun RemoteStatus(sample: RemoteMonitorSample, onDetails: () -> Unit,
    serverStatus: ParentServerStatus, onServer: () -> Unit, modifier: Modifier = Modifier) {
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    val level = sample.level
    val signalColor = when (level) {
        null -> neutral
        0, 1 -> MaterialTheme.colorScheme.error
        2 -> Color(0xFFCE8D22)
        else -> MaterialTheme.colorScheme.primary
    }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // No rounded button clipping: keep the full text aligned to the
            // preview edge, while the entire signal area remains clickable.
            Column(
                Modifier.weight(1.15f).heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onDetails)
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text(stringResource(R.string.remote_signal_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface)
                SignalBars(level, signalColor, neutral)
                Text(stringResource(sample.type), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface)
            }
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onServer).padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(R.string.parent_server_title),
                    style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                Text(stringResource(serverStatus.label),
                    style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                    color = when (serverStatus) {
                        ParentServerStatus.REACHABLE -> MaterialTheme.colorScheme.primary
                        ParentServerStatus.UNREACHABLE -> MaterialTheme.colorScheme.error
                        else -> neutral
                    })
            }
            Column(Modifier.weight(1.15f).padding(top = 4.dp), horizontalAlignment = Alignment.End) {
                Text(stringResource(R.string.remote_battery_title),
                    style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
                val battery = sample.battery
                Text(
                    if (battery == null) stringResource(R.string.remote_percent_unknown)
                    else stringResource(R.string.remote_percent, battery),
                    style = MaterialTheme.typography.titleMedium,
                    color = when {
                        battery == null -> neutral
                        battery <= 15 -> MaterialTheme.colorScheme.error
                        battery <= 30 -> Color(0xFFCE8D22)
                        else -> MaterialTheme.colorScheme.primary
                    }
                )
            }
        }
        if (sample != RemoteMonitorSample.NONE) {
            Text(stringResource(R.string.demo_badge), style = MaterialTheme.typography.labelSmall,
                color = neutral, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SignalBars(level: Int?, active: Color, inactive: Color) {
    Canvas(Modifier.size(width = 34.dp, height = 20.dp)) {
        val width = size.width / 7f
        for (i in 0 until 4) {
            val h = size.height * (i + 1) / 4f
            drawRect(
                color = if (level != null && i < level) active else inactive.copy(alpha = 0.30f),
                topLeft = Offset(i * width * 2f, size.height - h),
                size = Size(width, h)
            )
        }
    }
}

@Composable
internal fun ColumnScope.ParentMonitorScreen(server: String, sample: RemoteMonitorSample,
    expandPreview: Boolean, torchControl: @Composable () -> Unit,
    serverStatus: ParentServerStatus, onServer: () -> Unit,
    onDetails: () -> Unit, onFullScreen: () -> Unit) {
    RemoteStatus(sample, onDetails, serverStatus, onServer)
    CameraPreview(
        modifier = if (expandPreview) Modifier.fillMaxWidth().weight(1f)
            else Modifier.fillMaxWidth().aspectRatio(4f / 3f),
        audioOverlay = true, audioSpectrum = null, cameraStatus = null,
        torchPreview = false, topCameraControls = torchControl, onFullScreen = onFullScreen
    )
    Text(server.ifBlank { stringResource(R.string.no_server) },
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    Text(stringResource(R.string.not_ready), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
}

/** The landscape camera fills the page; even its title is an overlay. */
@Composable
internal fun ParentLandscapeScreen(
    sample: RemoteMonitorSample,
    serverStatus: ParentServerStatus,
    onServer: () -> Unit,
    torchControl: @Composable () -> Unit,
    onDetails: () -> Unit,
    onFullScreen: () -> Unit,
    onStop: () -> Unit,
    onSettings: () -> Unit
) {
    ParentLandscapePreview(
        modifier = Modifier.fillMaxSize(),
        sample = sample, serverStatus = serverStatus, onServer = onServer,
        torchControl = torchControl, onDetails = onDetails, expanded = false,
        onToggleFullScreen = onFullScreen, onStop = onStop, onSettings = onSettings
    )
}

/** Shared landscape overlay, in both normal and immersive views. */
@Composable
private fun ParentLandscapePreview(
    modifier: Modifier,
    sample: RemoteMonitorSample,
    serverStatus: ParentServerStatus,
    onServer: () -> Unit,
    torchControl: @Composable () -> Unit,
    onDetails: () -> Unit,
    expanded: Boolean,
    onToggleFullScreen: () -> Unit,
    onStop: () -> Unit,
    onSettings: () -> Unit
) {
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF85D8B9), onPrimary = Color(0xFF103C31),
        surface = Color(0xFF151719), onSurface = Color(0xFFE0EEE7),
        surfaceVariant = Color(0xFF252E2B), onSurfaceVariant = Color(0xFFC4D8CF)
    )) {
        Box(modifier) {
            // The camera itself spans the entire frame; controls do not reserve
            // an external row or column of image space.
            CameraPreview(modifier = Modifier.fillMaxSize(),
                audioOverlay = false, audioSpectrum = null, cameraStatus = null,
                torchPreview = false, edgeToEdge = true)
            Row(Modifier.fillMaxSize().safeDrawingPadding().padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ParentLandscapeInfo(
                    sample = sample, serverStatus = serverStatus,
                    onDetails = onDetails, onServer = onServer,
                    torchControl = torchControl, expanded = expanded,
                    onToggleFullScreen = onToggleFullScreen,
                    modifier = Modifier.width(84.dp).fillMaxHeight()
                )
                Column(Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    // Title is part of the picture, not an external header.
                    Surface(modifier = Modifier.align(Alignment.CenterHorizontally),
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Black.copy(alpha = 0.35f),
                        contentColor = Color(0xFFE0EEE7)) {
                        Text(stringResource(R.string.parent),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onStop,
                            modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFB3261E).copy(alpha = 0.80f),
                                contentColor = Color.White
                            )
                        ) {
                            Text(stringResource(R.string.exit_parent), textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelMedium)
                        }
                        Box(Modifier.weight(1.6f)) { FullScreenSpectrum(null) }
                    }
                    Surface(modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.35f),
                        contentColor = Color(0xFFE0EEE7)) {
                        Text(stringResource(R.string.not_ready),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }
                ParentLandscapeDock(
                    onSettings = onSettings,
                    modifier = Modifier.width(52.dp).fillMaxHeight()
                )
            }
        }
    }
}

/** Compact left-hand status rail; same remote values as the portrait view. */
@Composable
private fun ParentLandscapeInfo(
    sample: RemoteMonitorSample,
    serverStatus: ParentServerStatus,
    onDetails: () -> Unit,
    onServer: () -> Unit,
    torchControl: @Composable () -> Unit,
    expanded: Boolean,
    onToggleFullScreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    val level = sample.level
    val signalColor = when (level) {
        null -> neutral
        0, 1 -> MaterialTheme.colorScheme.error
        2 -> Color(0xFFCE8D22)
        else -> MaterialTheme.colorScheme.primary
    }
    val battery = sample.battery
    val batteryColor = when {
        battery == null -> neutral
        battery <= 15 -> MaterialTheme.colorScheme.error
        battery <= 30 -> Color(0xFFCE8D22)
        else -> MaterialTheme.colorScheme.primary
    }
    val signalDescription = stringResource(R.string.remote_signal_title) + ": " +
        if (level == null) stringResource(R.string.remote_no_data)
        else stringResource(R.string.remote_strength_value, level)
    Surface(modifier = modifier, shape = RoundedCornerShape(16.dp),
        color = Color.Black.copy(alpha = 0.42f), contentColor = Color(0xFFE0EEE7)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 3.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp)) {
            FullScreenToggle(expanded = expanded, onClick = onToggleFullScreen)
            Surface(shape = RoundedCornerShape(24.dp), color = Color.Black.copy(alpha = 0.35f)) {
                torchControl()
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 40.dp)
                .clickable(role = Role.Button, onClick = onDetails)
                .semantics { contentDescription = signalDescription },
                contentAlignment = Alignment.Center) {
                SignalBars(level, signalColor, neutral)
            }
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onDetails)
                .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(R.drawable.ui_battery),
                    contentDescription = stringResource(R.string.remote_battery_title),
                    modifier = Modifier.size(26.dp), tint = batteryColor)
                Text(if (battery == null) stringResource(R.string.remote_percent_unknown)
                    else stringResource(R.string.remote_percent, battery),
                    style = MaterialTheme.typography.labelLarge, color = batteryColor)
            }
            Column(Modifier.fillMaxWidth().heightIn(min = 36.dp)
                .clickable(role = Role.Button, onClick = onServer).padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.parent_server_title),
                    style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                Text(stringResource(serverStatus.label),
                    style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                    color = when (serverStatus) {
                        ParentServerStatus.REACHABLE -> MaterialTheme.colorScheme.primary
                        ParentServerStatus.UNREACHABLE -> MaterialTheme.colorScheme.error
                        else -> neutral
                    })
            }
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onDetails)
                .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.remote_power_title),
                    style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                Text(stringResource(when (sample.pluggedIn) {
                    true -> R.string.remote_charging_plugged
                    false -> R.string.remote_charging_unplugged
                    null -> R.string.remote_power_unknown
                }), style = MaterialTheme.typography.labelSmall, color = neutral,
                    textAlign = TextAlign.Center)
            }
            if (sample != RemoteMonitorSample.NONE) {
                Text(stringResource(R.string.remote_sample_short), style = MaterialTheme.typography.labelSmall,
                    color = neutral, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun ParentLandscapeDock(onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val controls = listOf(
        R.drawable.ui_volume to R.string.sound,
        R.drawable.ui_mic to R.string.microphone,
        R.drawable.ui_camera to R.string.camera,
        R.drawable.ui_bell to R.string.alerts
    )
    Surface(modifier = modifier, shape = RoundedCornerShape(24.dp),
        color = Color.Black.copy(alpha = 0.42f)) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            controls.forEach { (icon, label) ->
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    IconButton(onClick = {}, enabled = false,
                        modifier = Modifier.fillMaxHeight().width(48.dp)) {
                        Icon(painterResource(icon), stringResource(label), Modifier.size(24.dp))
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                IconButton(onClick = onSettings, modifier = Modifier.fillMaxHeight().width(48.dp),
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )) {
                    Icon(painterResource(R.drawable.ui_settings),
                        stringResource(R.string.global_settings), Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
internal fun ParentFullScreenCamera(sample: RemoteMonitorSample, torchControl: @Composable () -> Unit,
    serverStatus: ParentServerStatus, onServer: () -> Unit,
    onDetails: () -> Unit,
    onExit: () -> Unit, onStop: () -> Unit, landscape: Boolean, onSettings: () -> Unit) {
    if (landscape) {
        ParentLandscapePreview(
            modifier = Modifier.fillMaxSize(), sample = sample, serverStatus = serverStatus,
            onServer = onServer, torchControl = torchControl, onDetails = onDetails,
            expanded = true, onToggleFullScreen = onExit, onStop = onStop, onSettings = onSettings
        )
        return
    }
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF85D8B9), onPrimary = Color(0xFF103C31),
        surface = Color(0xFF151719), onSurface = Color(0xFFE0EEE7),
        surfaceVariant = Color(0xFF252E2B), onSurfaceVariant = Color(0xFFC4D8CF)
    )) {
        Box(Modifier.fillMaxSize()) {
            CameraPreview(modifier = Modifier.fillMaxSize(), audioOverlay = false,
                audioSpectrum = null, cameraStatus = null, torchPreview = false, edgeToEdge = true)
            Column(Modifier.fillMaxSize().padding(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FullScreenToggle(expanded = true, onClick = onExit)
                    Surface(modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(16.dp), color = Color.Black.copy(alpha = 0.48f),
                        contentColor = Color(0xFFE0EEE7)) {
                        RemoteStatus(sample, onDetails, serverStatus, onServer,
                            Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                    Surface(shape = RoundedCornerShape(24.dp), color = Color.Black.copy(alpha = 0.35f)) {
                        torchControl()
                    }
                }
                Spacer(Modifier.weight(1f))
                FullScreenSpectrum(null)
                Spacer(Modifier.height(6.dp))
                Surface(shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.48f)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Text(stringResource(R.string.demo_badge), style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE0EEE7), textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth())
                        MonitorDock(position = 0f, onSettings = onSettings, compact = true)
                    }
                }
            }
        }
    }
}

@Composable
internal fun RemoteMonitorDetails(sample: RemoteMonitorSample, front: Boolean,
    onSample: (RemoteMonitorSample) -> Unit, onFront: (Boolean) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.remote_connection_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.remote_telemetry_unavailable))
                HorizontalDivider()
                Text(stringResource(R.string.remote_type_detail, stringResource(sample.type)))
                Text(stringResource(R.string.remote_strength_detail,
                    if (sample.level == null) stringResource(R.string.remote_no_data)
                    else stringResource(R.string.remote_strength_value, sample.level)))
                Text(stringResource(R.string.remote_battery_detail,
                    if (sample.battery == null) stringResource(R.string.remote_percent_unknown)
                    else stringResource(R.string.remote_percent, sample.battery)))
                Text(stringResource(R.string.remote_charging_detail, stringResource(when (sample.pluggedIn) {
                    true -> R.string.remote_charging_plugged
                    false -> R.string.remote_charging_unplugged
                    null -> R.string.remote_no_data
                })))
                Text(stringResource(R.string.remote_connection_state))
                Text(stringResource(R.string.remote_last_update))
                Text(stringResource(R.string.remote_camera_detail,
                    stringResource(if (sample == RemoteMonitorSample.NONE) R.string.remote_no_data
                        else if (front) R.string.camera_front else R.string.camera_rear)))
                HorizontalDivider()
                Text(stringResource(R.string.remote_sample_title), style = MaterialTheme.typography.titleSmall)
                for (choice in RemoteMonitorSample.entries) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = sample == choice, onClick = { onSample(choice) })
                        TextButton(onClick = { onSample(choice) }) {
                            Text(stringResource(when (choice) {
                                RemoteMonitorSample.NONE -> R.string.remote_sample_off
                                RemoteMonitorSample.WIFI -> R.string.remote_sample_wifi
                                RemoteMonitorSample.MOBILE -> R.string.remote_sample_mobile
                            }))
                        }
                    }
                }
                if (sample != RemoteMonitorSample.NONE) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.remote_front_sample), Modifier.weight(1f))
                        Switch(checked = front, onCheckedChange = onFront)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}

/** A remote command preview only. Never accesses the parent's local hardware. */
@Composable
internal fun RemoteTorchButton(hasSample: Boolean, torch: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(
            painterResource(if (torch && hasSample) R.drawable.ui_flashlight else R.drawable.ui_flashlight_off),
            contentDescription = stringResource(when {
                !hasSample -> R.string.remote_torch_no_data
                torch -> R.string.torch_on
                else -> R.string.torch_off
            }),
            modifier = Modifier.size(26.dp),
            tint = when {
                !hasSample -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                torch -> Color(0xFFFFD66B)
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}
