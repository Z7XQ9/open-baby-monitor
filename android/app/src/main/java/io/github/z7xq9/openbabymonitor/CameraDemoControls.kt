package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Local baby-unit UI demo. Feature flags describe declared device hardware,
 * not whether a lens or flash actually works. No hardware is opened here.
 */
@Composable
internal fun CameraDemoControls(
    front: Boolean,
    torch: Boolean,
    canSwitch: Boolean,
    hasCamera: Boolean,
    canUseTorch: Boolean,
    onSwitch: () -> Unit,
    onTorch: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            stringResource(R.string.camera_demo_label),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onSwitch,
                enabled = canSwitch,
                modifier = Modifier.weight(1f).heightIn(min = 60.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(8.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(painterResource(R.drawable.ui_switch_camera), stringResource(R.string.switch_camera),
                        Modifier.size(24.dp))
                    Text(
                        stringResource(if (!hasCamera) R.string.camera_missing
                            else if (front) R.string.camera_front else R.string.camera_rear),
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            OutlinedButton(
                onClick = onTorch,
                enabled = canUseTorch,
                modifier = Modifier.weight(1f).heightIn(min = 60.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(8.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (torch) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surface,
                    contentColor = if (torch) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onSurface
                )
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(painterResource(R.drawable.ui_flashlight), null, Modifier.size(24.dp))
                    Text(stringResource(if (torch) R.string.torch_on else R.string.torch_off),
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        if (!canUseTorch) {
            Text(stringResource(R.string.torch_demo_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth())
        }
    }
}
