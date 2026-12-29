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
import kotlinx.coroutines.launch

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
    var confirmUpgrade by remember { mutableStateOf(false) }
    var upgrading by remember { mutableStateOf(false) }
    var upgradeFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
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
                    Text(stringResource(if (report.tlsSigning) R.string.identity_tls_ready else R.string.identity_tls_not_ready),
                        color = if (report.tlsSigning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    if (report.legacy && !report.tlsSigning) {
                        OutlinedButton(onClick = { confirmUpgrade = true }, enabled = !upgrading,
                            modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.identity_tls_upgrade))
                        }
                    }
                    Text(stringResource(R.string.identity_fingerprint),
                        style = MaterialTheme.typography.labelMedium)
                    SelectionContainer {
                        Text(report.fingerprint, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (upgrading) CircularProgressIndicator(Modifier.size(24.dp))
            if (upgradeFailed) Text(stringResource(R.string.identity_tls_upgrade_failed),
                color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = onTest, enabled = !state.checking && !upgrading,
                modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.identity_retest))
            }
            Text(stringResource(R.string.identity_not_peer_verified),
                style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirmUpgrade) {
        AlertDialog(onDismissRequest = { confirmUpgrade = false },
            title = { Text(stringResource(R.string.identity_tls_upgrade)) },
            text = { Text(stringResource(R.string.identity_tls_upgrade_help)) },
            confirmButton = { TextButton(onClick = {
                confirmUpgrade = false
                upgrading = true
                upgradeFailed = false
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { DeviceIdentity.upgradeForTls() }
                        onTest()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        upgradeFailed = true
                        onTest()
                    } finally {
                        upgrading = false
                    }
                }
            }) { Text(stringResource(R.string.answer_yes)) } },
            dismissButton = { TextButton(onClick = { confirmUpgrade = false }) {
                Text(stringResource(R.string.answer_no))
            } })
    }
}
