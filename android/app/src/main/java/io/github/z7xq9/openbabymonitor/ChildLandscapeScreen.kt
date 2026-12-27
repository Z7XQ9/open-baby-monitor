package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Landscape coordinates correspond to the portrait mockup rotated counterclockwise:
 * portrait top becomes the left edge, portrait bottom the right edge.
 * Text and touch targets are upright in Android's landscape coordinate system.
 */
@Composable
internal fun ChildLandscapeScreen(
    network: DeviceNetwork,
    onNetwork: () -> Unit,
    cameraControls: @Composable () -> Unit,
    camera: @Composable () -> Unit,
    viewers: @Composable () -> Unit,
    modeControl: @Composable () -> Unit,
    onHome: () -> Unit,
    onSettings: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 8.dp)) {
        val titleWidth = if (maxWidth < 650.dp) 72.dp else 80.dp
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // The title stays in the original portrait header region. Home is
            // below it, rather than in a new footer across the landscape screen.
            Box(Modifier.width(titleWidth).fillMaxHeight()) {
                Text(
                    stringResource(R.string.header_child),
                    modifier = Modifier.align(Alignment.Center).fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium
                )
                TextButton(onClick = onHome, modifier = Modifier.align(Alignment.BottomCenter),
                    contentPadding = PaddingValues(horizontal = 0.dp)) {
                    Text(stringResource(R.string.home_title), style = MaterialTheme.typography.labelMedium)
                }
            }

            // Same physical toolbar region as on portrait. In logical
            // landscape coordinates the network icon is at the bottom.
            Box(Modifier.width(48.dp).fillMaxHeight()) {
                Column(Modifier.align(Alignment.TopCenter),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    // Reverse visual order relative to the original portrait row.
                    // Individual controls are still the shared camera controls.
                    cameraControls()
                }
                val networkLabel = stringResource(R.string.network_settings_title)
                IconButton(onClick = onNetwork,
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .semantics { contentDescription = networkLabel }) {
                    SignalIcon(online = false, offline = network == DeviceNetwork.OFFLINE)
                }
            }

            // Measure the status control first (unweighted), then give the
            // preview and viewer list a shared, height-constrained content area.
            // Neither card is stretched independently of the other.
            Column(Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val gap = 8.dp
                    val listMinimum = minOf(208.dp, maxWidth * 0.42f)
                    val availableForImage = (maxWidth - listMinimum - gap).coerceAtLeast(0.dp)
                    val imageWidth = minOf(maxHeight * (4f / 3f), availableForImage)
                    val sharedHeight = imageWidth * (3f / 4f)
                    Row(
                        Modifier.fillMaxWidth().height(sharedHeight)
                            .align(Alignment.TopStart),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(Modifier.width(imageWidth).fillMaxHeight()) { camera() }
                        Box(Modifier.weight(1f).fillMaxHeight()) { viewers() }
                    }
                }
                // A full-width status control keeps the original text readable
                // without making the viewer card shorter than the camera.
                modeControl()
            }
            LandscapeDock(onSettings)
        }
    }
}

@Composable
private fun LandscapeDock(onSettings: () -> Unit) {
    val controls = listOf(
        R.drawable.ui_volume to R.string.sound,
        R.drawable.ui_mic to R.string.microphone,
        R.drawable.ui_camera to R.string.camera,
        R.drawable.ui_bell to R.string.alerts
    )
    Column(Modifier.width(52.dp).fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally) {
        controls.forEach { (icon, label) ->
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                IconButton(onClick = {}, enabled = false) {
                    Icon(painterResource(icon), stringResource(label))
                }
            }
        }
        FloatingActionButton(
            onClick = onSettings, modifier = Modifier.size(52.dp),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ) {
            Icon(painterResource(R.drawable.ui_settings), stringResource(R.string.global_settings))
        }
    }
}
