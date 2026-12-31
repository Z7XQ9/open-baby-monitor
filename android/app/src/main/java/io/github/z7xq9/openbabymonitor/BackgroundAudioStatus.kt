package io.github.z7xq9.openbabymonitor

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import kotlin.math.roundToInt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
internal fun BackgroundAudioStatus(parentConfigured: Boolean) {
    val state by AudioMonitorService.state.collectAsState()
    val context = LocalContext.current
    if (parentConfigured && !state.child) ParentNoiseControls()
    if (state.phase == AudioPhase.IDLE) return
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(if (state.child) R.string.bg_audio_child else R.string.bg_audio_parent),
                style = MaterialTheme.typography.titleMedium)
            val message = when (state.phase) {
                AudioPhase.LIVE -> if (state.child) R.string.audio_trial_sending else R.string.noise_parent_live
                AudioPhase.RECOVERING -> R.string.audio_relay_interrupted
                AudioPhase.STOPPING -> R.string.audio_relay_stopping
                AudioPhase.STOPPED -> R.string.audio_relay_stop_confirmed
                AudioPhase.UNCONFIRMED -> R.string.audio_relay_stop_unconfirmed
                AudioPhase.FAILED -> R.string.bg_audio_failed
                else -> R.string.audio_trial_wait
            }
            Text(stringResource(message), color = if (state.phase in listOf(AudioPhase.RECOVERING,
                AudioPhase.FAILED, AudioPhase.UNCONFIRMED)) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary)
            if (state.phase == AudioPhase.RECOVERING)
                Text(stringResource(R.string.audio_relay_retry, state.attempt))
            state.error?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
            if (state.busy) Text(stringResource(R.string.bg_audio_lock_help),
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(enabled = state.phase != AudioPhase.STOPPING,
                onClick = { AudioMonitorService.requestStop(context) }) {
                Text(stringResource(if (state.busy) R.string.audio_trial_stop else R.string.close))
            }
        }
    }
}

@Composable
private fun ParentNoiseControls() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("monitor_settings", Context.MODE_PRIVATE) }
    var muted by remember { mutableStateOf(prefs.getBoolean(NOISE_ONLY_PREF, false)) }
    var threshold by remember { mutableStateOf(prefs.getInt(NOISE_THRESHOLD_PREF, NOISE_DEFAULT).coerceIn(NOISE_MIN, NOISE_MAX)) }
    var notificationsReady by remember { mutableStateOf(AudioMonitorService.noiseNotificationsReady(context)) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.noise_settings), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(stringResource(R.string.noise_only), modifier = Modifier.weight(1f))
                Switch(checked = muted, onCheckedChange = {
                    notificationsReady = AudioMonitorService.noiseNotificationsReady(context)
                    if (!it || notificationsReady) {
                        prefs.edit().putBoolean(NOISE_ONLY_PREF, it).apply()
                        muted = it
                    }
                })
            }
            Text(stringResource(R.string.noise_help), style = MaterialTheme.typography.bodySmall)
            if (muted) {
                Text(stringResource(R.string.noise_threshold, threshold))
                Slider(value = threshold.toFloat(), onValueChange = {
                    threshold = it.roundToInt()
                    prefs.edit().putInt(NOISE_THRESHOLD_PREF, threshold).apply()
                }, valueRange = NOISE_MIN.toFloat()..NOISE_MAX.toFloat(), steps = NOISE_MAX - NOISE_MIN - 1)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.noise_sensitive), style = MaterialTheme.typography.labelSmall)
                    Text(stringResource(R.string.noise_less_sensitive), style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = {
                    threshold = NOISE_DEFAULT
                    prefs.edit().putInt(NOISE_THRESHOLD_PREF, threshold).apply()
                }) { Text(stringResource(R.string.noise_reset)) }
            }
            if (!notificationsReady) {
                Text(stringResource(R.string.noise_notification_warning), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }) { Text(stringResource(R.string.bg_audio_notifications)) }
                TextButton(onClick = { notificationsReady = AudioMonitorService.noiseNotificationsReady(context) }) {
                    Text(stringResource(R.string.tls_peer_refresh))
                }
            }
        }
    }
}
