package io.github.z7xq9.openbabymonitor

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.media.AudioManager
import android.media.ToneGenerator
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicBoolean
import java.io.IOException
import javax.net.ssl.SSLException
import java.security.cert.CertificateException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private class AudioRun(val pin: PeerPin, val viaServer: Boolean = false) {
    val progress = AtomicLong(0L)
    val confirmed = AtomicBoolean(false)
    val stalled = AtomicBoolean(false)
    val stopped = AtomicBoolean(false)
    val stopRequested = AtomicBoolean(false)
    fun resetAttempt() {
        progress.set(0L)
        confirmed.set(false)
        stalled.set(false)
    }
}

// Never downgrade TLS, accept a different identity, or retry a refusal of
// credentials. Retry transport failures with a completely new TLS session.
private fun retryableAudioFailure(error: Exception, stalled: Boolean,
    reconnecting: Boolean, attemptDeadline: Long): Boolean {
    val causes = generateSequence<Throwable>(error) { it.cause }.take(8).toList()
    if (causes.any { it is SSLException || it is CertificateException || it is SecurityException })
        return false
    val http = causes.filterIsInstance<PairingHttpError>().firstOrNull()
    if (http != null) return http.status in setOf(409, 502, 503, 504)
    if (causes.any { it is IOException }) return true
    return error is IllegalStateException &&
        (stalled || (reconnecting && SystemClock.elapsedRealtime() >= attemptDeadline))
}

@Composable
internal fun AudioTrialPanel(credential: PairingCredential, own: String, pins: List<PeerPin>,
    lifecycle: Lifecycle, localAllowed: (String) -> Boolean,
    roster: ParentRoster, accessPending: Boolean, onPrepareAudio: (String, String) -> Boolean,
    server: String, root: String?) {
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
    key(server, root, credential, own, pins, foreground, granted) {
        var address by remember { mutableStateOf("") }
        var wifi by remember { mutableStateOf(localWifiAddress(context)) }
        var running by remember { mutableStateOf<AudioRun?>(null) }
        var live by remember { mutableStateOf(false) }
        var result by remember { mutableStateOf<PeerTlsTest.Result?>(null) }
        var failure by remember { mutableStateOf<String?>(null) }
        var interrupted by remember { mutableStateOf(false) }
        var reconnecting by remember { mutableStateOf(false) }
        var restored by remember { mutableStateOf(false) }
        var retryCount by remember { mutableStateOf(0) }
        var stopping by remember { mutableStateOf(false) }
        var confirmedStop by remember { mutableStateOf(false) }
        var unconfirmedStop by remember { mutableStateOf(false) }
        // A graceful stop is bounded. If the relay or peer is unresponsive,
        // cancel locally and explicitly report that remote delivery is unknown.
        LaunchedEffect(running, stopping) {
            val active = running ?: return@LaunchedEffect
            if (!stopping) return@LaunchedEffect
            delay(4000)
            if (running === active) {
                active.stopped.set(true)
                unconfirmedStop = true
                running = null
                stopping = false
                live = false
                reconnecting = false
                interrupted = false
                restored = false
            }
        }
        // Audible alert is a foreground diagnostic only. System volume and
        // device policy may suppress it. The on-screen warning stays visible.
        LaunchedEffect(interrupted) {
            if (interrupted && !child) {
                val tone = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 80) }.getOrNull()
                try {
                    repeat(3) {
                        runCatching { tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 450) }
                        delay(650)
                    }
                } finally { runCatching { tone?.release() } }
            }
        }
        LaunchedEffect(running) {
            val active = running ?: return@LaunchedEffect
            if (!active.viaServer) return@LaunchedEffect
            while (running === active) {
                val last = active.progress.get()
                if (last > 0L && SystemClock.elapsedRealtime() - last >= RelayAudioTrial.STALL_MS) {
                    active.stalled.set(true)
                    if (!active.stopRequested.get()) interrupted = true
                    live = false
                    restored = false
                } else if (active.confirmed.get() && !active.stalled.get()) {
                    if (!active.stopRequested.get()) {
                        if (interrupted || reconnecting) restored = true
                        live = true
                        interrupted = false
                        reconnecting = false
                    }
                }
                delay(100)
            }
        }
        var setupPin by remember { mutableStateOf<PeerPin?>(null) }
        var setupUnit by remember { mutableStateOf<ParentAccess?>(null) }
        var setupFailed by remember { mutableStateOf(false) }
        val readyPins = if (child) pins.filter { it.allowed && it.parentId != null } else pins
        // Keep the dialog open across ordinary server roster refreshes, but
        // revalidate the selected association at the actual commit.
        val claimedIds = pins.mapNotNull { it.parentId }.toSet()

        LaunchedEffect(running) {
            val active = running ?: return@LaunchedEffect
            val permitted = {
                !active.stopped.get() && localAllowed(active.pin.fingerprint) &&
                    (!child || microphoneGranted())
            }
            try {
                check(permitted())
                if (active.viaServer) {
                    // One sequential worker: a previous blocking HTTP request
                    // must unwind before a new attempt can replace its nonce.
                    val hardDeadline = SystemClock.elapsedRealtime() + 240_000L
                    var hadAuthenticatedMode = false
                    var recoveryDeadline = 0L
                    var retries = 0
                    while (running === active && permitted()) {
                        val now = SystemClock.elapsedRealtime()
                        if (now >= hardDeadline || (recoveryDeadline != 0L && now >= recoveryDeadline))
                            error("Audio recovery deadline")
                        val retrying = retries > 0
                        val joinTimeout = minOf(if (retrying) 12_000L else 40_000L,
                            hardDeadline - now,
                            if (recoveryDeadline != 0L) recoveryDeadline - now else Long.MAX_VALUE)
                        val attemptDeadline = now + joinTimeout
                        active.resetAttempt()
                        live = false
                        try {
                            val completed = RelayAudioTrial.run(server, root, credential, own,
                                active.pin.fingerprint,
                                allowed = { permitted() && !active.stalled.get() },
                                onLive = {
                                    withContext(Dispatchers.Main) {
                                        if (running === active) {
                                            hadAuthenticatedMode = true
                                            active.progress.set(SystemClock.elapsedRealtime())
                                        }
                                    }
                                },
                                onProgress = {
                                    active.progress.set(SystemClock.elapsedRealtime())
                                    active.confirmed.set(true)
                                },
                                stopRequested = { active.stopRequested.get() },
                                joinTimeoutMs = joinTimeout,
                                overallDeadline = hardDeadline)
                            if (running === active) {
                                if (completed.stopped) confirmedStop = true
                                else result = completed.result
                                interrupted = false
                                reconnecting = false
                                restored = false
                            }
                            break
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (!permitted() || running !== active || active.stopRequested.get()) throw e
                            val last = active.progress.get()
                            val stalled = active.stalled.get() ||
                                (last > 0L && SystemClock.elapsedRealtime() - last >= RelayAudioTrial.STALL_MS)
                            // If actual authenticated data resumed, this is a
                            // new outage, but never extend the hard run limit.
                            if (active.confirmed.get()) recoveryDeadline = 0L
                            if (!hadAuthenticatedMode ||
                                !retryableAudioFailure(e, stalled, retrying, attemptDeadline) ||
                                retries >= 8) throw e
                            if (recoveryDeadline == 0L)
                                recoveryDeadline = minOf(hardDeadline, SystemClock.elapsedRealtime() + 90_000L)
                            active.stalled.set(true)
                            active.progress.set(0L)
                            active.confirmed.set(false)
                            interrupted = true
                            reconnecting = true
                            restored = false
                            live = false
                            retries++
                            retryCount = retries
                            delay(if (retries == 1) 750L else 1500L)
                        }
                    }
                } else {
                    val target = if (child) requireNotNull(wifi)
                        else requireNotNull(PeerTlsTest.privateAddress(address))
                    val completed = AudioTrial.run(child, target, own, active.pin.fingerprint,
                        allowed = { permitted() && localWifiAddress(context) == wifi },
                        onLive = { withContext(Dispatchers.Main) {
                            if (running === active) live = true
                        } })
                    if (running === active) result = completed
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (running === active) {
                    if (active.stopRequested.get()) {
                        unconfirmedStop = true
                        interrupted = false
                    } else {
                        if (active.viaServer && (live || active.progress.get() > 0L ||
                                reconnecting || active.stalled.get())) interrupted = true
                        failure = generateSequence<Throwable>(e) { it.cause }.take(5)
                            .joinToString(" → ") { it.javaClass.simpleName }
                    }
                }
            } finally {
                if (running === active) {
                    running = null
                    live = false
                    reconnecting = false
                    stopping = false
                }
            }
        }

        HorizontalDivider()
        Text(stringResource(R.string.audio_trial_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.audio_trial_help), style = MaterialTheme.typography.bodySmall)
        if (Build.VERSION.SDK_INT < 29) Text(stringResource(R.string.tls_peer_unsupported))
        else if (pins.isEmpty()) Text(stringResource(R.string.audio_setup_no_pin))
        else {
            if (child) {
                pins.forEach { pin ->
                    key(pin.fingerprint) {
                        val ready = pin in readyPins
                        Text(pin.label, style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(when {
                            pin.parentId == null -> R.string.audio_setup_unlinked
                            !pin.allowed -> R.string.audio_setup_blocked
                            else -> R.string.audio_setup_ready
                        }), color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                        if (!ready) {
                            OutlinedButton(onClick = {
                                setupFailed = false
                                setupUnit = null
                                setupPin = pin
                            }, enabled = foreground && running == null && !accessPending && roster.loaded &&
                                roster.units.any { it.id == pin.parentId || it.id !in claimedIds },
                                modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.audio_setup_action, pin.label))
                            }
                            if (!roster.loaded) Text(stringResource(R.string.audio_setup_loading),
                                style = MaterialTheme.typography.bodySmall)
                            else if (roster.units.none { it.id == pin.parentId || it.id !in claimedIds })
                                Text(stringResource(R.string.audio_setup_no_unit), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (setupFailed) Text(stringResource(R.string.audio_setup_failed),
                    color = MaterialTheme.colorScheme.error)
            }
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
            readyPins.forEach { pin ->
                OutlinedButton(onClick = {
                    live = false
                    result = null
                    failure = null
                    interrupted = false
                    reconnecting = false
                    restored = false
                    retryCount = 0
                    stopping = false
                    confirmedStop = false
                    unconfirmedStop = false
                    running = AudioRun(pin)
                }, enabled = foreground && running == null && wifi != null &&
                    (if (child) granted else PeerTlsTest.privateAddress(address) != null),
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.audio_trial_start, pin.label))
                }
                OutlinedButton(onClick = {
                    live = false
                    result = null
                    failure = null
                    interrupted = false
                    reconnecting = false
                    restored = false
                    retryCount = 0
                    stopping = false
                    confirmedStop = false
                    unconfirmedStop = false
                    running = AudioRun(pin, viaServer = true)
                }, enabled = foreground && running == null && validServer(server) && (!child || granted),
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.audio_relay_start, pin.label))
                }
            }
            if (readyPins.isNotEmpty()) Text(stringResource(R.string.audio_relay_help),
                style = MaterialTheme.typography.bodySmall)
            if (running != null) {
                CircularProgressIndicator(Modifier.size(24.dp))
                if (running?.viaServer == true) Text(stringResource(R.string.audio_relay_title))
                Text(if (stopping) stringResource(R.string.audio_relay_stopping)
                    else if (reconnecting) stringResource(R.string.audio_relay_retry, retryCount)
                    else stringResource(if (!live) R.string.audio_trial_wait
                        else if (child) R.string.audio_trial_sending else R.string.audio_trial_receiving))
                OutlinedButton(enabled = !stopping, onClick = {
                    val active = running
                    if (active?.viaServer == true && live && !reconnecting && !active.stalled.get()) {
                        active.stopRequested.set(true)
                        stopping = true
                    } else {
                        active?.stopped?.set(true)
                        if (active?.viaServer == true) unconfirmedStop = true
                        running = null
                        live = false
                        reconnecting = false
                        interrupted = false
                        restored = false
                    }
                }) {
                    Text(stringResource(R.string.audio_trial_stop))
                }
            }
            if (interrupted) {
                Text(stringResource(R.string.audio_relay_interrupted),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(if (running?.viaServer == true)
                    R.string.audio_relay_recovering_help else R.string.audio_relay_interrupted_help),
                    style = MaterialTheme.typography.bodySmall)
                if (running == null) TextButton(onClick = { interrupted = false }) {
                    Text(stringResource(R.string.close))
                }
            }
            if (restored && !interrupted) {
                Text(stringResource(R.string.audio_relay_restored),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            }
            if (confirmedStop) Text(stringResource(R.string.audio_relay_stop_confirmed),
                color = MaterialTheme.colorScheme.primary)
            if (unconfirmedStop) Text(stringResource(R.string.audio_relay_stop_unconfirmed),
                color = MaterialTheme.colorScheme.error)
            result?.let {
                Text(stringResource(R.string.audio_trial_done), color = MaterialTheme.colorScheme.primary)
                Text(it.protocol + " · " + it.cipher, style = MaterialTheme.typography.bodySmall)
            }
            failure?.let {
                Text(stringResource(R.string.audio_trial_failed), color = MaterialTheme.colorScheme.error)
                SelectionContainer { Text(it, style = MaterialTheme.typography.labelSmall) }
            }
        }
        setupPin?.let { pin ->
            if (setupUnit == null) {
                AlertDialog(onDismissRequest = { setupPin = null },
                    title = { Text(stringResource(R.string.audio_setup_choose)) },
                    text = {
                        Column(Modifier.heightIn(max = 320.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.audio_setup_choose_help, pin.label))
                            roster.units.filter { it.id == pin.parentId || it.id !in claimedIds }.forEach { unit ->
                                TextButton(onClick = { setupUnit = unit }, enabled = roster.loaded && !accessPending,
                                    modifier = Modifier.fillMaxWidth()) {
                                    Text(unit.name ?: stringResource(R.string.roster_parent,
                                        unit.id.takeLast(8).uppercase(java.util.Locale.ROOT)))
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { setupPin = null }) { Text(stringResource(R.string.close)) } })
            } else {
                val unit = requireNotNull(setupUnit)
                AlertDialog(onDismissRequest = { setupUnit = null; setupPin = null },
                    title = { Text(stringResource(R.string.audio_setup_confirm)) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(unit.name ?: stringResource(R.string.roster_parent,
                                unit.id.takeLast(8).uppercase(java.util.Locale.ROOT)))
                            Text(pin.label)
                            SelectionContainer { Text(pin.fingerprint.chunked(2).joinToString(":")) }
                            Text(stringResource(R.string.audio_setup_confirm_help))
                        }
                    },
                    confirmButton = { TextButton(enabled = !accessPending && roster.loaded, onClick = {
                        setupFailed = !onPrepareAudio(unit.id, pin.fingerprint)
                        setupUnit = null
                        setupPin = null
                    }) { Text(stringResource(R.string.audio_setup_allow)) } },
                    dismissButton = { TextButton(onClick = { setupUnit = null; setupPin = null }) {
                        Text(stringResource(R.string.close))
                    } })
            }
        }
    }
}
