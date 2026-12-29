package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class IdentityState(
    val report: DeviceIdentity.Report? = null,
    val checking: Boolean = true,
    val failed: Boolean = false
)

@Composable
internal fun rememberDeviceIdentity(attempt: Int): IdentityState {
    var state by remember { mutableStateOf(IdentityState()) }
    LaunchedEffect(attempt) {
        state = IdentityState()
        state = try {
            val report = withContext(Dispatchers.IO) { DeviceIdentity.loadAndTest() }
            IdentityState(report = report, checking = false)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            IdentityState(checking = false, failed = true)
        }
    }
    return state
}

@Composable
internal fun DeviceIdentityPanel(state: IdentityState, onTest: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.identity_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.identity_help), style = MaterialTheme.typography.bodySmall)
            when {
                state.checking -> {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Text(stringResource(R.string.working))
                }
                state.failed -> Text(stringResource(R.string.identity_failed),
                    color = MaterialTheme.colorScheme.error)
                else -> state.report?.let { report ->
                    Text(stringResource(R.string.identity_test_pass),
                        color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(when (report.hardwareBacked) {
                        true -> R.string.identity_hardware
                        false -> R.string.identity_software
                        null -> R.string.identity_hardware_unknown
                    }), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.identity_fingerprint),
                        style = MaterialTheme.typography.labelMedium)
                    SelectionContainer {
                        Text(report.fingerprint, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            OutlinedButton(onClick = onTest, enabled = !state.checking,
                modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.identity_retest))
            }
            Text(stringResource(R.string.identity_not_peer_verified),
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
