package io.github.z7xq9.openbabymonitor

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

private class CameraRun(val pin: PeerPin, val viaServer: Boolean = false,
    val preview: Boolean = false) {
    val trace = CameraTrial.Trace()
}

@Composable
internal fun CameraTrialPanel(credential: PairingCredential, own: String, pins: List<PeerPin>,
    lifecycle: Lifecycle, localAllowed: (String) -> Boolean, server: String, root: String?) {
    val context = LocalContext.current
    val child = credential.role == "child"
    fun cameraGranted() = context.checkSelfPermission(Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(cameraGranted()) }
    var foreground by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    val resumed = remember(lifecycle) { AtomicBoolean(foreground) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            resumed.set(foreground)
            granted = cameraGranted()
        }
        lifecycle.addObserver(observer)
        resumed.set(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose {
            resumed.set(false)
            lifecycle.removeObserver(observer)
        }
    }
    val audioState by AudioMonitorService.state.collectAsState()
    key(server, root, credential, own, pins, foreground, granted, audioState.busy) {
        var wifi by remember { mutableStateOf(localWifiAddress(context)) }
        var address by remember { mutableStateOf("") }
        var running by remember { mutableStateOf<CameraRun?>(null) }
        var live by remember { mutableStateOf(false) }
        var bitmap by remember { mutableStateOf<Bitmap?>(null) }
        var count by remember { mutableIntStateOf(0) }
        var previewMode by remember { mutableStateOf(false) }
        var firstFrameAt by remember { mutableStateOf<Long?>(null) }
        var fps by remember { mutableStateOf(0.0) }
        var measuredFrames by remember { mutableIntStateOf(0) }
        var captureMs by remember { mutableStateOf(0.0) }
        var sendMs by remember { mutableStateOf(0.0) }
        var passed by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(running) {
            val active = running ?: return@LaunchedEffect
            try {
                val allowed = {
                    (resumed.get() || active.trace.deny("NOT_FOREGROUND")) &&
                        (!AudioMonitorService.isBusy() || active.trace.deny("AUDIO_ACTIVE")) &&
                        (localAllowed(active.pin.fingerprint) || active.trace.deny("LOCAL_ACCESS")) &&
                        (!child || cameraGranted() || active.trace.deny("CAMERA_PERMISSION"))
                }
                val onLive: suspend () -> Unit = {
                    withContext(Dispatchers.Main) { if (running === active) live = true }
                }
                val onFrame: suspend (Bitmap, Int) -> Unit = { image, index ->
                    withContext(Dispatchers.Main) {
                        if (running === active) {
                            val now = SystemClock.elapsedRealtime()
                            if (index == 1) firstFrameAt = now
                            val first = firstFrameAt
                            if (index > 1 && first != null && now > first)
                                fps = (index - 1) * 1000.0 / (now - first)
                            bitmap = image
                            count = index
                        }
                    }
                }
                if (active.viaServer) {
                    RelayCameraTrial.run(context.applicationContext, server, root, credential, own,
                        active.pin.fingerprint, allowed, active.trace, onLive, onFrame,
                        preview = active.preview, onPreviewStats = { frames, capture, send ->
                            withContext(Dispatchers.Main) {
                                if (running === active) {
                                    measuredFrames = frames
                                    captureMs = capture
                                    sendMs = send
                                }
                            }
                        })
                } else {
                    val wifiAtStart = requireNotNull(wifi)
                    val target = if (child) wifiAtStart else requireNotNull(PeerTlsTest.privateAddress(address))
                    CameraTrial.run(context.applicationContext, child, target, own, active.pin.fingerprint,
                        allowed = { allowed() && (localWifiAddress(context.applicationContext) == wifiAtStart ||
                            active.trace.deny("WIFI_CHANGED")) },
                        trace = active.trace, onLive = onLive, onFrame = onFrame)
                }
                if (running === active) passed = true
            } catch (e: TimeoutCancellationException) {
                if (running === active) {
                    bitmap = null
                    count = 0
                    failure = active.trace.describe(e)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (running === active) {
                    bitmap = null
                    count = 0
                    failure = active.trace.describe(e)
                }
            } finally {
                if (running === active) {
                    running = null
                    live = false
                }
            }
        }
        HorizontalDivider()
        Text(stringResource(R.string.camera_trial_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.camera_trial_help), style = MaterialTheme.typography.bodySmall)
        when {
            Build.VERSION.SDK_INT < 29 -> Text(stringResource(R.string.tls_peer_unsupported))
            audioState.busy -> Text(stringResource(R.string.camera_trial_stop_audio))
            pins.isEmpty() -> Text(stringResource(R.string.audio_trial_no_peer))
            else -> {
                if (wifi == null) Text(stringResource(R.string.tls_peer_no_wifi))
                else if (child) SelectionContainer {
                    Text(stringResource(R.string.tls_peer_address, wifi?.hostAddress.orEmpty()))
                }
                TextButton(onClick = { wifi = localWifiAddress(context) }, enabled = running == null) {
                    Text(stringResource(R.string.tls_peer_refresh))
                }
                if (!child) OutlinedTextField(address, { address = it.take(15) },
                    label = { Text(stringResource(R.string.tls_peer_enter_address)) },
                    singleLine = true, enabled = running == null, modifier = Modifier.fillMaxWidth())
                if (child && !granted) OutlinedButton(onClick = {
                    permission.launch(Manifest.permission.CAMERA)
                }) { Text(stringResource(R.string.camera_trial_permission)) }
                pins.forEach { pin ->
                    OutlinedButton(onClick = {
                        bitmap = null
                        count = 0
                        previewMode = false
                        firstFrameAt = null
                        fps = 0.0
                        measuredFrames = 0
                        captureMs = 0.0
                        sendMs = 0.0
                        passed = false
                        failure = null
                        running = CameraRun(pin)
                    }, enabled = foreground && running == null && wifi != null &&
                        (if (child) granted else PeerTlsTest.privateAddress(address) != null),
                        modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.camera_trial_start, pin.label))
                    }
                    OutlinedButton(onClick = {
                        bitmap = null
                        count = 0
                        previewMode = false
                        firstFrameAt = null
                        fps = 0.0
                        measuredFrames = 0
                        captureMs = 0.0
                        sendMs = 0.0
                        passed = false
                        failure = null
                        running = CameraRun(pin, viaServer = true)
                    }, enabled = foreground && running == null && validServer(server) && (!child || granted),
                        modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.camera_relay_start, pin.label))
                    }
                    OutlinedButton(onClick = {
                        bitmap = null
                        count = 0
                        previewMode = true
                        firstFrameAt = null
                        fps = 0.0
                        measuredFrames = 0
                        captureMs = 0.0
                        sendMs = 0.0
                        passed = false
                        failure = null
                        running = CameraRun(pin, viaServer = true, preview = true)
                    }, enabled = foreground && running == null && validServer(server) && (!child || granted),
                        modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.camera_preview_start, pin.label))
                    }
                }
                Text(stringResource(R.string.camera_relay_help), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.camera_preview_help), style = MaterialTheme.typography.bodySmall)
                if (running != null) {
                    if (running?.preview == true) Text(stringResource(R.string.camera_preview_title))
                    else if (running?.viaServer == true) Text(stringResource(R.string.camera_relay_title))
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Text(stringResource(if (live) R.string.camera_trial_live else R.string.audio_trial_wait))
                    OutlinedButton(onClick = {
                        running = null
                        live = false
                        bitmap = null
                        count = 0
                    }) { Text(stringResource(R.string.camera_trial_stop)) }
                }
                if (previewMode)
                    Text(stringResource(R.string.camera_preview_ws_status),
                        style = MaterialTheme.typography.bodyMedium)
                if (previewMode && child && measuredFrames > 0)
                    Text(stringResource(R.string.camera_preview_capture_stats, measuredFrames, captureMs, sendMs),
                        style = MaterialTheme.typography.bodyMedium)
                bitmap?.let { image ->
                    Image(image.asImageBitmap(), contentDescription = stringResource(R.string.camera_trial_title),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp), contentScale = ContentScale.Fit)
                    Text(stringResource(R.string.camera_trial_count, count,
                        if (previewMode) CameraTrial.PREVIEW_FRAMES else CameraTrial.FRAMES))
                    if (previewMode && count >= 2)
                        Text(stringResource(R.string.camera_preview_fps, fps),
                            style = MaterialTheme.typography.bodyMedium)
                    if (running == null)
                        Text(stringResource(R.string.camera_preview_last), style = MaterialTheme.typography.bodySmall)
                    if (running == null) TextButton(onClick = { bitmap = null; count = 0 }) {
                        Text(stringResource(R.string.close))
                    }
                }
                if (passed) Text(stringResource(R.string.camera_trial_pass), color = MaterialTheme.colorScheme.primary)
                failure?.let {
                    Text(stringResource(R.string.camera_trial_fail), color = MaterialTheme.colorScheme.error)
                    Text(stringResource(R.string.camera_trial_diagnostic),
                        style = MaterialTheme.typography.bodyMedium)
                    SelectionContainer { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}
