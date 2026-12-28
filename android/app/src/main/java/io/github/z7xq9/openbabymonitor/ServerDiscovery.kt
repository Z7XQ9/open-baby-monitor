package io.github.z7xq9.openbabymonitor

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import kotlin.coroutines.resume

private const val SERVICE_TYPE = "_obm._tcp."
private const val SCAN_MS = 15_000L

private data class LocalServer(val name: String, val url: String)
private data class DiscoveryEvent(val service: NsdServiceInfo, val found: Boolean)

// Discovery is an untrusted hint only. The existing save/import/TLS test
// workflow must still establish identity; never import trust from mDNS.
@Suppress("DEPRECATION")
private fun discoveryEvents(manager: NsdManager) = callbackFlow<DiscoveryEvent> {
    val listener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) = Unit
        override fun onDiscoveryStopped(serviceType: String) = Unit
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            close(IllegalStateException("NSD start failed: $errorCode"))
        }
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            if (serviceInfo.serviceType.trimEnd('.').equals(SERVICE_TYPE.trimEnd('.'), ignoreCase = true)) {
                trySend(DiscoveryEvent(serviceInfo, true))
            }
        }
        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
            trySend(DiscoveryEvent(serviceInfo, false))
        }
    }
    try {
        manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
    } catch (e: Exception) {
        close(e)
    }
    awaitClose { runCatching { manager.stopServiceDiscovery(listener) } }
}

// Resolve one service at a time for compatibility with Android 8+. A
// canceled scan ignores late results; legacy resolution has no cancel API.
@Suppress("DEPRECATION")
private suspend fun resolveServer(manager: NsdManager, service: NsdServiceInfo): LocalServer? =
    suspendCancellableCoroutine { continuation ->
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                if (continuation.isActive) continuation.resume(null)
            }
            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                if (!continuation.isActive) return
                val addresses = if (Build.VERSION.SDK_INT >= 34) serviceInfo.hostAddresses
                    else listOfNotNull(serviceInfo.host)
                // First prototype: IPv4 on the local network only. No
                // automatic requests to advertised addresses or ports.
                val address = addresses.filterIsInstance<Inet4Address>()
                    .firstOrNull { it.isSiteLocalAddress || it.isLinkLocalAddress }
                val port = serviceInfo.port
                val url = if (address != null && port in 1..65535) {
                    "https://" + address.hostAddress + if (port == 443) "" else ":$port"
                } else null
                continuation.resume(url?.takeIf(::validServer)?.let {
                    LocalServer(serviceInfo.serviceName.take(120), it)
                })
            }
        }
        try {
            manager.resolveService(service, listener)
        } catch (_: Exception) {
            if (continuation.isActive) continuation.resume(null)
        }
    }

private suspend fun scanServers(context: Context, onUpdate: (List<LocalServer>) -> Unit) {
    val manager = context.getSystemService(NsdManager::class.java)
        ?: error("NSD unavailable")
    val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    // Older Android devices need a multicast lock for mDNS. Release it
    // when the bounded scan ends or the screen leaves the foreground.
    val lock = runCatching {
        wifi?.createMulticastLock("open-baby-monitor-discovery")?.apply {
            setReferenceCounted(false)
            acquire()
        }
    }.getOrNull()
    val found = linkedMapOf<String, LocalServer>()
    try {
        withTimeoutOrNull(SCAN_MS) {
            discoveryEvents(manager).collect { event ->
                val key = event.service.serviceName
                if (!event.found) {
                    found.remove(key)
                } else if (found.size < 32 && !found.containsKey(key)) {
                    resolveServer(manager, event.service)?.let { found[key] = it }
                }
                onUpdate(found.values.distinctBy { it.url }.toList())
            }
        }
    } finally {
        runCatching { if (lock?.isHeld == true) lock.release() }
    }
}

@Composable
internal fun ServerDiscoveryPanel(lifecycle: Lifecycle, enabled: Boolean, onSelect: (String) -> Unit) {
    val context = LocalContext.current.applicationContext
    var foreground by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    var generation by remember { mutableStateOf(0) }
    var servers by remember { mutableStateOf(emptyList<LocalServer>()) }
    var scanning by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(generation, foreground, enabled) {
        if (foreground && enabled) {
            servers = emptyList()
            failed = false
            scanning = true
            try {
                scanServers(context) { servers = it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                scanning = false
            }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.discovery_title), style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            OutlinedButton(onClick = { generation++ }, enabled = enabled && foreground && !scanning) {
                Text(stringResource(R.string.discovery_scan))
            }
            if (scanning) CircularProgressIndicator(modifier = Modifier.size(24.dp))
        }
        if (scanning) Text(stringResource(R.string.discovery_searching))
        else if (failed) Text(stringResource(R.string.discovery_failed), color = MaterialTheme.colorScheme.error)
        else if (servers.isEmpty()) Text(stringResource(R.string.discovery_empty))
        servers.forEach { server ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(server.name, style = MaterialTheme.typography.titleSmall)
                    Text(server.url, style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.discovery_unverified),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { onSelect(server.url) }, enabled = enabled) {
                        Text(stringResource(R.string.discovery_choose))
                    }
                }
            }
        }
        Text(stringResource(R.string.discovery_help), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
