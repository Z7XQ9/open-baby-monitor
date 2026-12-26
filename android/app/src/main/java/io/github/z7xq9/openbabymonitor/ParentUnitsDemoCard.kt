package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun ParentUnitsDemoCard(
    phoneAllowed: Boolean,
    browserAllowed: Boolean,
    onPhoneAllowed: (Boolean) -> Unit,
    onBrowserAllowed: (Boolean) -> Unit
) {
    OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.parent_units_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.parent_units_empty), style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text(stringResource(R.string.parent_units_demo),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            ViewerDemoRow(R.string.viewer_phone_name, R.string.viewer_phone_type,
                R.drawable.ui_viewer_phone, online = phoneAllowed, allowed = phoneAllowed,
                onAllowed = onPhoneAllowed)
            HorizontalDivider()
            ViewerDemoRow(R.string.viewer_browser_name, R.string.viewer_browser_type,
                R.drawable.ui_viewer_browser, online = false, allowed = browserAllowed,
                onAllowed = onBrowserAllowed)
        }
    }
}

@Composable
private fun ViewerDemoRow(name: Int, type: Int, icon: Int, online: Boolean, allowed: Boolean,
    onAllowed: (Boolean) -> Unit) {
    var showInfo by remember { mutableStateOf(false) }
    val displayName = stringResource(name)
    val status = when {
        !allowed -> R.string.viewer_blocked
        online -> R.string.viewer_online
        else -> R.string.viewer_offline
    }
    val description = stringResource(status)
    val accessLabel = stringResource(R.string.viewer_access, displayName)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { showInfo = true },
            modifier = Modifier.semantics { contentDescription = description }) {
            SignalIcon(online = online && allowed, offline = !online || !allowed)
        }
        Icon(painterResource(icon), stringResource(type), Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(displayName, style = MaterialTheme.typography.bodyMedium)
            Text(description, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = allowed, onCheckedChange = onAllowed,
            modifier = Modifier.semantics { contentDescription = accessLabel })
    }
    if (showInfo) {
        AlertDialog(onDismissRequest = { showInfo = false },
            title = { Text(displayName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(description)
                    Text(stringResource(when {
                        !allowed -> R.string.viewer_blocked_detail
                        online -> R.string.viewer_online_detail
                        else -> R.string.viewer_offline_detail
                    }))
                    Text(stringResource(R.string.parent_units_demo), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text(stringResource(R.string.close)) } })
    }
}
