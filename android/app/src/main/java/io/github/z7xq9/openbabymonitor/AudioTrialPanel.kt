package io.github.z7xq9.openbabymonitor

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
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
import kotlinx.coroutines.withContext

private class AudioRun(val pin: PeerPin)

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
    val serviceState by AudioMonitorService.state.collectAsState()
    var notificationReady by remember { mutableStateOf(AudioMonitorService.notificationsReady(context)) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationReady = AudioMonitorService.notificationsReady(context)
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            notificationReady = AudioMonitorService.notificationsReady(context)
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
        var startFailed by remember { mutableStateOf(false) }
        var setupPin by remember { mutableStateOf<PeerPin?>(null) }
        var setupUnit by remember { mutableStateOf<ParentAccess?>(null) }
        var setupFailed by remember { mutableStateOf(false) }
        val readyPins = if (child) pins.filter { it.allowed && it.parentId != null } else pins
        // Keep the dialog open across ordinary server roster refreshes, but
        // revalidate the selected association at the actual commit.
        val claimedIds = pins.mapNotNull { it.parentId }.toSet()

        LaunchedEffect(running) {
            val active = running ?: return@LaunchedEffect
            try {
                val target = if (child) requireNotNull(wifi)
                    else requireNotNull(PeerTlsTest.privateAddress(address))
                val completed = AudioTrial.run(child, target, own, active.pin.fingerprint,
                    allowed = {
                        !AudioMonitorService.isBusy() && localAllowed(active.pin.fingerprint) &&
                            (!child || microphoneGranted()) && localWifiAddress(context) == wifi
                    },
                    onLive = { withContext(Dispatchers.Main) { if (running === active) live = true } })
                if (running === active) result = completed
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (running === active) failure = generateSequence<Throwable>(e) { it.cause }.take(5)
                    .joinToString(" → ") { it.javaClass.simpleName }
            } finally {
                if (running === active) { running = null; live = false }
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
            if (!notificationReady) {
                Text(stringResource(R.string.bg_audio_notifications_required),
                    color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
                }) { Text(stringResource(R.string.bg_audio_notifications)) }
                TextButton(onClick = { notificationReady = AudioMonitorService.notificationsReady(context) }) {
                    Text(stringResource(R.string.tls_peer_refresh))
                }
            }
            readyPins.forEach { pin ->
                OutlinedButton(onClick = {
                    live = false
                    result = null
                    failure = null
                    running = AudioRun(pin)
                }, enabled = foreground && running == null && !serviceState.busy && wifi != null &&
                    (if (child) granted else PeerTlsTest.privateAddress(address) != null),
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.audio_trial_start, pin.label))
                }
                OutlinedButton(onClick = {
                    startFailed = !AudioMonitorService.start(context, server, root, credential, own, pin.fingerprint)
                }, enabled = foreground && running == null && !serviceState.busy && notificationReady &&
                    validServer(server) && (!child || granted), modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.audio_relay_start, pin.label))
                }
            }
            if (readyPins.isNotEmpty()) Text(stringResource(R.string.audio_relay_help),
                style = MaterialTheme.typography.bodySmall)
            if (startFailed) Text(stringResource(R.string.bg_audio_failed), color = MaterialTheme.colorScheme.error)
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
