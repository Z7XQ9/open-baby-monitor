package io.github.z7xq9.openbabymonitor

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CancellationException
import java.net.Inet4Address

// Do not change VPN configuration or select a different network behind the user's back.
internal fun localWifiAddress(context: Context): Inet4Address? {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val network = cm.activeNetwork ?: return null
    val caps = cm.getNetworkCapabilities(network) ?: return null
    if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return null
    return cm.getLinkProperties(network)?.linkAddresses
        ?.mapNotNull { it.address as? Inet4Address }
        ?.firstOrNull { PeerTlsTest.privateAddress(it.hostAddress.orEmpty()) != null }
}

@Composable
internal fun PeerTlsPanel(credential: PairingCredential, own: String, pins: List<PeerPin>,
    lifecycle: Lifecycle, localAllowed: (String) -> Boolean) {
    val context = LocalContext.current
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
    key(credential, own, pins, foreground) {
        val child = credential.role == "child"
        var address by remember { mutableStateOf("") }
        var wifi by remember { mutableStateOf(localWifiAddress(context)) }
        var running by remember { mutableStateOf<PeerPin?>(null) }
        var result by remember { mutableStateOf<PeerTlsTest.Result?>(null) }
        var failure by remember { mutableStateOf<PeerTlsTest.Failure?>(null) }
        val supported = Build.VERSION.SDK_INT >= 29
        LaunchedEffect(running) {
            val pin = running ?: return@LaunchedEffect
            try {
                result = if (child) PeerTlsTest.listen(requireNotNull(wifi), own, pin.fingerprint) { localAllowed(pin.fingerprint) }
                    else PeerTlsTest.connect(requireNotNull(PeerTlsTest.privateAddress(address)), own, pin.fingerprint)
            } catch (e: CancellationException) {
                throw e
            } catch (e: PeerTlsTest.Failure) {
                failure = e
            } catch (e: Exception) {
                failure = PeerTlsTest.Failure(PeerTlsTest.Stage.IDENTITY, e.javaClass.simpleName)
            } finally {
                running = null
            }
        }
        HorizontalDivider()
        Text(stringResource(R.string.tls_peer_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.tls_peer_help), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(if (child) R.string.tls_peer_role_child else R.string.tls_peer_role_parent))
        if (pins.isEmpty()) {
            Text(stringResource(R.string.tls_peer_no_pin), color = MaterialTheme.colorScheme.error)
        } else if (!supported) {
            Text(stringResource(R.string.tls_peer_unsupported))
        } else {
            if (child) {
                if (wifi == null) Text(stringResource(R.string.tls_peer_no_wifi))
                else SelectionContainer {
                    Text(stringResource(R.string.tls_peer_address, wifi?.hostAddress.orEmpty()))
                }
                TextButton(onClick = { wifi = localWifiAddress(context) }, enabled = running == null) {
                    Text(stringResource(R.string.tls_peer_refresh))
                }
            } else {
                OutlinedTextField(address, { address = it.take(15) },
                    label = { Text(stringResource(R.string.tls_peer_enter_address)) },
                    singleLine = true, enabled = running == null, modifier = Modifier.fillMaxWidth())
            }
            Text(stringResource(if (child) R.string.tls_peer_child_help else R.string.tls_peer_parent_help),
                style = MaterialTheme.typography.bodySmall)
            pins.forEach { pin ->
                OutlinedButton(onClick = {
                    result = null
                    failure = null
                    running = pin
                }, enabled = foreground && running == null &&
                    (if (child) wifi != null else PeerTlsTest.privateAddress(address) != null),
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.tls_peer_start, pin.label))
                }
            }
            if (running != null) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Text(stringResource(if (child) R.string.tls_peer_wait_child else R.string.tls_peer_wait))
                // Changing the run state cancels the effect. Socket operations
                // have bounded timeouts and the listener checks cancellation.
                TextButton(onClick = { running = null; result = null; failure = null }) {
                    Text(stringResource(R.string.close))
                }
            }
            result?.let {
                Text(stringResource(R.string.tls_peer_pass), color = MaterialTheme.colorScheme.primary)
                Text(it.protocol + " · " + it.cipher, style = MaterialTheme.typography.bodySmall)
            }
            failure?.let { problem ->
                val reason = when (problem.stage) {
                    PeerTlsTest.Stage.IDENTITY -> R.string.tls_peer_error_identity
                    PeerTlsTest.Stage.LISTEN -> R.string.tls_peer_error_listen
                    PeerTlsTest.Stage.WAIT -> R.string.tls_peer_error_wait
                    PeerTlsTest.Stage.CONNECT -> R.string.tls_peer_error_connect
                    PeerTlsTest.Stage.HANDSHAKE -> R.string.tls_peer_error_handshake
                    PeerTlsTest.Stage.ECHO -> R.string.tls_peer_error_echo
                }
                Text(stringResource(reason), color = MaterialTheme.colorScheme.error)
                SelectionContainer { Text(problem.type, style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}
