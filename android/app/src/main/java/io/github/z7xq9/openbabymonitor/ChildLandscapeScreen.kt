package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Child-only landscape arrangement. Android rotates the surface; the layout
 * remeasures using available safe-area dimensions rather than fixed device sizes.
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
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val networkLabel = stringResource(R.string.network_settings_title)
            IconButton(onClick = onNetwork,
                modifier = Modifier.semantics { contentDescription = networkLabel }) {
                SignalIcon(online = false, offline = network == DeviceNetwork.OFFLINE)
            }
            cameraControls()
            Text(stringResource(R.string.child), modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
            // Preserve a visually centered title while leaving the left toolbar in place.
            Spacer(Modifier.width(144.dp))
        }
        Row(Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BoxWithConstraints(Modifier.weight(1.3f).fillMaxHeight()) {
                // Keep the original left edge and fit the 4:3 image into the
                // available landscape height without stretching the image.
                val imageWidth = minOf(maxWidth, maxHeight * (4f / 3f))
                Box(Modifier.width(imageWidth).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                    Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f)) { camera() }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) { viewers() }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { modeControl() }
            TextButton(onClick = onHome, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(stringResource(R.string.home_title), style = MaterialTheme.typography.labelLarge)
            }
            MonitorDock(position = 2f, onSettings = onSettings,
                modifier = Modifier.width(224.dp), compact = true)
        }
    }
}
