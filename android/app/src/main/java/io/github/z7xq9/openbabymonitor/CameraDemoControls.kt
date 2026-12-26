package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/**
 * Compact local camera toolbar. UI demo only: no camera or flash is opened.
 * Availability is based on declared device features and selected lens.
 * The flashlight preview can be tested independently of monitoring state.
 */
@Composable
internal fun CameraDemoControls(
    front: Boolean,
    torch: Boolean,
    canSwitch: Boolean,
    canUseTorch: Boolean,
    onSwitch: () -> Unit,
    onTorch: () -> Unit
) {
    IconButton(onClick = onSwitch, enabled = canSwitch, modifier = Modifier.size(48.dp)) {
        Icon(
            painterResource(R.drawable.ui_switch_camera),
            contentDescription = stringResource(if (front) R.string.switch_to_rear else R.string.switch_to_front),
            modifier = Modifier.size(26.dp),
            tint = if (!canSwitch) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                else MaterialTheme.colorScheme.primary
        )
    }
    IconButton(onClick = onTorch, enabled = canUseTorch, modifier = Modifier.size(48.dp)) {
        Icon(
            painterResource(if (torch) R.drawable.ui_flashlight else R.drawable.ui_flashlight_off),
            contentDescription = stringResource(when {
                !canUseTorch -> R.string.torch_demo_help
                torch -> R.string.torch_on
                else -> R.string.torch_off
            }),
            modifier = Modifier.size(26.dp),
            tint = when {
                !canUseTorch -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                torch -> if (androidx.compose.foundation.isSystemInDarkTheme()) Color(0xFFFFD66B) else Color(0xFF906000)
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}
