package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
internal fun BackgroundAudioStatus() {
    val state by AudioMonitorService.state.collectAsState()
    if (state.phase == AudioPhase.IDLE) return
    val context = LocalContext.current
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(if (state.child) R.string.bg_audio_child else R.string.bg_audio_parent),
                style = MaterialTheme.typography.titleMedium)
            val message = when (state.phase) {
                AudioPhase.LIVE -> if (state.child) R.string.audio_trial_sending else R.string.audio_trial_receiving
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
