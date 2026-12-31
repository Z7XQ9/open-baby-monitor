package io.github.z7xq9.openbabymonitor

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class AudioRun(val pin: PeerPin)

@Composable
internal fun AudioTrialPanel(credential: PairingCredential, own: String, pins: List<PeerPin>,
    lifecycle: Lifecycle, localAllowed: (String) -> Boolean) {
    val context = LocalContext.current
    val child = credential.role == "child"
    fun microphoneGranted() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(microphoneGranted()) }
    var foreground by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            granted = microphoneGranted()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    key(credential, own, pins, foreground, granted) {
        var address by remember { mutableStateOf("") }
        var wifi by remember { mutableStateOf(localWifiAddress(context)) }
        var running by remember { mutableStateOf<AudioRun?>(null) }
        var live by remember { mutableStateOf(false) }
        var result by remember { mutableStateOf<PeerTlsTest.Result?>(null) }
        var failure by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(running) {
            val active = running ?: return@LaunchedEffect
            try {
                check(!child || microphoneGranted())
                val target = if (child) requireNotNull(wifi)
                    else requireNotNull(PeerTlsTest.privateAddress(address))
                result = AudioTrial.run(child, target, own, active.pin.fingerprint,
                    allowed = {
                        localAllowed(active.pin.fingerprint) &&
                            (!child || microphoneGranted()) &&
                            localWifiAddress(context) == wifi
                    },
                    onLive = { withContext(Dispatchers.Main) { live = true } })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = generateSequence<Throwable>(e) { it.cause }.take(5)
                    .joinToString(" → ") { it.javaClass.simpleName }
            } finally {
                if (running === active) {
                    running = null
                    live = false
                }
            }
        }

        HorizontalDivider()
        Text(stringResource(R.string.audio_trial_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.audio_trial_help), style = MaterialTheme.typography.bodySmall)
        if (Build.VERSION.SDK_INT < 29) Text(stringResource(R.string.tls_peer_unsupported))
        else if (pins.isEmpty()) Text(stringResource(R.string.audio_trial_no_peer))
        else {
            if (wifi == null) Text(stringResource(R.string.tls_peer_no_wifi))
            if (child && wifi != null) SelectionContainer {
                Text(stringResource(R.string.tls_peer_address, wifi?.hostAddress.orEmpty()))
            }
            TextButton(onClick = { wifi = localWifiAddress(context) }, enabled = running == null) {
                Text(stringResource(R.string.tls_peer_refresh))
            }
            if (!child) OutlinedTextField(address, { address = it.take(15) },
                label = { Text(stringResource(R.string.tls_peer_enter_address)) },
                enabled = running == null, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (child && !granted) {
                OutlinedButton(onClick = { permission.launch(Manifest.permission.RECORD_AUDIO) },
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.audio_trial_permission))
                }
            }
            pins.forEach { pin ->
                OutlinedButton(onClick = {
                    live = false
                    result = null
                    failure = null
                    running = AudioRun(pin)
                }, enabled = foreground && running == null && wifi != null &&
                    (if (child) granted else PeerTlsTest.privateAddress(address) != null),
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.audio_trial_start, pin.label))
                }
            }
            if (running != null) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Text(stringResource(if (!live) R.string.audio_trial_wait
                    else if (child) R.string.audio_trial_sending else R.string.audio_trial_receiving))
                OutlinedButton(onClick = { running = null; live = false }) {
                    Text(stringResource(R.string.audio_trial_stop))
                }
            }
            result?.let {
                Text(stringResource(R.string.audio_trial_done), color = MaterialTheme.colorScheme.primary)
                Text(it.protocol + " · " + it.cipher, style = MaterialTheme.typography.bodySmall)
            }
            failure?.let {
                Text(stringResource(R.string.audio_trial_failed), color = MaterialTheme.colorScheme.error)
                SelectionContainer { Text(it, style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}
