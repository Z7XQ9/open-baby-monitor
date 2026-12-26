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
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 12.dp)) {
        val titleWidth = if (maxWidth < 650.dp) 76.dp else 96.dp
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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

            // Image and viewer list occupy the old portrait middle. Keep
            // the former left margin at the landscape bottom, with no
            // artificial empty column between the image and the list.
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val listMinimum = minOf(200.dp, maxWidth * 0.48f)
                val imageWidth = minOf(maxHeight * (4f / 3f),
                    (maxWidth - listMinimum - 8.dp).coerceAtLeast(0.dp),
                    maxWidth * 0.60f)
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.width(imageWidth).fillMaxHeight(),
                        contentAlignment = Alignment.BottomStart) {
                        Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f)) { camera() }
                    }
                    Column(Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.weight(1f).fillMaxWidth()) { viewers() }
                        modeControl()
                    }
                }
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
