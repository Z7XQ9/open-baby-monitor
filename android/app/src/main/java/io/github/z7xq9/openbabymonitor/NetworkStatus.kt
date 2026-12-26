package io.github.z7xq9.openbabymonitor

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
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

private enum class SimAvailability { PRESENT, ABSENT, UNSUPPORTED, UNKNOWN }

// Read only logical SIM slot states; no phone identifiers or runtime phone permissions.
@Suppress("DEPRECATION")
private fun simAvailability(context: Context): SimAvailability {
    if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
        return SimAvailability.UNSUPPORTED
    }
    return runCatching {
        val telephony = context.getSystemService(TelephonyManager::class.java)
            ?: return@runCatching SimAvailability.UNKNOWN
        val count = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            telephony.activeModemCount
        } else telephony.phoneCount
        if (count <= 0) return@runCatching SimAvailability.UNKNOWN
        val states = (0 until count).map { telephony.getSimState(it) }
        when {
            states.any { it == TelephonyManager.SIM_STATE_READY ||
                it == TelephonyManager.SIM_STATE_PIN_REQUIRED ||
                it == TelephonyManager.SIM_STATE_PUK_REQUIRED ||
                it == TelephonyManager.SIM_STATE_NETWORK_LOCKED } -> SimAvailability.PRESENT
            states.all { it == TelephonyManager.SIM_STATE_ABSENT } -> SimAvailability.ABSENT
            else -> SimAvailability.UNKNOWN
        }
    }.getOrDefault(SimAvailability.UNKNOWN)
}

@Composable
internal fun NetworkSettingsDialog(network: DeviceNetwork, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var notice by remember { mutableStateOf<Int?>(null) }
    fun open(vararg actions: String) {
        notice = null
        // Some OEMs accept a settings intent but show no visible UI. Use full
        // settings activities instead of the transient Internet panel.
        if (!actions.any { action ->
                runCatching { context.startActivity(Intent(action)); true }.getOrDefault(false)
            }) {
            notice = R.string.network_settings_failed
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
                OutlinedButton(onClick = {
                    open(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS)
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.network_wifi_settings)) }
                OutlinedButton(onClick = {
                    when (simAvailability(context)) {
                        SimAvailability.ABSENT -> notice = R.string.network_no_sim
                        SimAvailability.UNSUPPORTED -> notice = R.string.network_no_mobile_hardware
                        // Unknown/locked SIM states must not be mistaken for an absent SIM.
                        SimAvailability.PRESENT, SimAvailability.UNKNOWN ->
                            open(Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS)
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.network_mobile_settings)) }
                Text(stringResource(R.string.network_mobile_path),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                notice?.let { message ->
                    Text(stringResource(message), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}
