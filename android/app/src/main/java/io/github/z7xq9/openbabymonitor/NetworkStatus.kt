package io.github.z7xq9.openbabymonitor

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

internal enum class DeviceNetwork { UNKNOWN, OFFLINE, WIFI, CELLULAR, OTHER }

@Composable
internal fun rememberDeviceNetwork(): DeviceNetwork {
    val context = LocalContext.current.applicationContext
    val manager = remember(context) { context.getSystemService(ConnectivityManager::class.java) }
    var state by remember { mutableStateOf(DeviceNetwork.UNKNOWN) }
    DisposableEffect(manager) {
        val handler = Handler(Looper.getMainLooper())
        var disposed = false
        fun refresh() {
            if (disposed) return
            state = runCatching {
                if (manager == null) DeviceNetwork.UNKNOWN
                else {
                    val active = manager.activeNetwork
                    val caps = active?.let { manager.getNetworkCapabilities(it) }
                    when {
                        active == null -> DeviceNetwork.OFFLINE
                        caps == null -> DeviceNetwork.UNKNOWN
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> DeviceNetwork.WIFI
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> DeviceNetwork.CELLULAR
                        else -> DeviceNetwork.OTHER
                    }
                }
            }.getOrDefault(DeviceNetwork.UNKNOWN)
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { handler.post { refresh() } }
            override fun onLost(network: Network) { handler.post { refresh() } }
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                handler.post { refresh() }
            }
        }
        val registered = runCatching {
            manager?.registerDefaultNetworkCallback(callback)
            manager != null
        }.getOrDefault(false)
        refresh()
        onDispose {
            disposed = true
            if (registered) runCatching { manager?.unregisterNetworkCallback(callback) }
        }
    }
    return state
}

@Composable
internal fun SignalIcon(online: Boolean, offline: Boolean, modifier: Modifier = Modifier) {
    val tint = when {
        online -> MaterialTheme.colorScheme.primary
        offline -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Icon(painterResource(if (offline) R.drawable.ui_signal_off else R.drawable.ui_signal_on),
        contentDescription = null, modifier = modifier.size(26.dp), tint = tint)
}

private fun DeviceNetwork.label(): Int = when (this) {
    DeviceNetwork.UNKNOWN -> R.string.network_unknown
    DeviceNetwork.OFFLINE -> R.string.network_offline
    DeviceNetwork.WIFI -> R.string.network_wifi
    DeviceNetwork.CELLULAR -> R.string.network_cellular
    DeviceNetwork.OTHER -> R.string.network_other
}

@Composable
internal fun NetworkStatusButton(network: DeviceNetwork, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, modifier = modifier,
        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)) {
        SignalIcon(online = false, offline = network == DeviceNetwork.OFFLINE)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(network.label()), style = MaterialTheme.typography.labelLarge,
                color = if (network == DeviceNetwork.OFFLINE) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface)
            Text(stringResource(R.string.network_monitor_inactive),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun NetworkSettingsDialog(network: DeviceNetwork, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var launchFailed by remember { mutableStateOf(false) }
    fun open(action: String, fallback: String) {
        launchFailed = false
        val success = runCatching { context.startActivity(Intent(action)); true }.getOrDefault(false)
        if (!success) {
            launchFailed = !runCatching { context.startActivity(Intent(fallback)); true }.getOrDefault(false)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.network_settings_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(network.label()), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.network_monitor_inactive))
                Text(stringResource(R.string.network_metered_warning),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    OutlinedButton(onClick = {
                        open(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, Settings.ACTION_WIRELESS_SETTINGS)
                    }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.network_internet_settings)) }
                }
                OutlinedButton(onClick = {
                    open(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.network_wifi_settings)) }
                OutlinedButton(onClick = {
                    open(Settings.ACTION_DATA_ROAMING_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.network_mobile_settings)) }
                if (launchFailed) Text(stringResource(R.string.network_settings_failed),
                    color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}
