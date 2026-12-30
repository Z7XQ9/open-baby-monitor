package io.github.z7xq9.openbabymonitor

import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import org.json.JSONArray
import java.security.MessageDigest

// A local expected identity, not proof of possession or permission to stream.
// Never populate these records from a server response.
internal data class PeerPin(val fingerprint: String, val label: String)

internal fun clearPeerPins(prefs: SharedPreferences) {
    prefs.edit().remove("peer_pin_scope").remove("peer_pins").apply()
}

private fun pinScope(credential: PairingCredential, ownFingerprint: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(("OBM local pin scope v1:" + credential.role + ":" +
            credential.token + ":" + ownFingerprint).toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

private fun displayFingerprint(value: String): String = value.chunked(2).joinToString(":")

private fun loadPins(prefs: SharedPreferences, scope: String): List<PeerPin> {
    if (prefs.getString("peer_pin_scope", null) != scope) return emptyList()
    val array = JSONArray(prefs.getString("peer_pins", "[]"))
    require(array.length() <= 100)
    return (0 until array.length()).map {
        val record = array.getJSONObject(it)
        val fingerprint = record.getString("fingerprint")
        val label = record.getString("label")
        require(fingerprint.matches(Regex("[0-9A-F]{64}")) && label.isNotBlank() && label.length <= 60)
        PeerPin(fingerprint, label)
    }.also { require(it.map { pin -> pin.fingerprint }.distinct().size == it.size) }
}

private fun savePins(prefs: SharedPreferences, scope: String, pins: List<PeerPin>): Boolean {
    val array = JSONArray()
    pins.forEach { pin ->
        array.put(org.json.JSONObject().put("fingerprint", pin.fingerprint).put("label", pin.label))
    }
    // A user action must not claim persistence if writing to disk fails.
    return prefs.edit().putString("peer_pin_scope", scope)
        .putString("peer_pins", array.toString()).commit()
}

@Composable
internal fun PeerIdentityPanel(prefs: SharedPreferences, credential: PairingCredential?,
    identity: IdentityState, server: String, root: String?, lifecycle: Lifecycle) {
    val own = identity.report?.fingerprint?.let(::normalizedFingerprint)
    if (credential == null || own == null || identity.failed || identity.checking) {
        Text(stringResource(R.string.tls_peer_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(if (credential == null) R.string.tls_peer_no_credential
            else R.string.tls_peer_no_identity), style = MaterialTheme.typography.bodySmall)
        return
    }
    val scope = remember(credential, own) { pinScope(credential, own) }
    key(scope) {
        val initial = remember { runCatching { loadPins(prefs, scope) } }
        var pins by remember { mutableStateOf(initial.getOrDefault(emptyList())) }
        var draft by remember { mutableStateOf("") }
        var label by remember { mutableStateOf("") }
        var candidate by remember { mutableStateOf<PeerPin?>(null) }
        var remove by remember { mutableStateOf<PeerPin?>(null) }
        var failed by remember { mutableStateOf(initial.isFailure) }
        val normalized = normalizedFingerprint(draft)
        val limit = if (credential.role == "parent") 1 else 100
        val canAdd = !failed && pins.size < limit && normalized.matches(Regex("[0-9A-F]{64}")) &&
            normalized != own && pins.none { it.fingerprint == normalized } && label.trim().isNotEmpty()

        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.peer_pin_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(if (credential.role == "child") R.string.peer_pin_child_help
                    else R.string.peer_pin_parent_help), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.peer_pin_warning), style = MaterialTheme.typography.bodySmall)
                if (failed) {
                    Text(stringResource(R.string.peer_pin_storage_failed), color = MaterialTheme.colorScheme.error)
                } else {
                    if (pins.isEmpty()) Text(stringResource(R.string.peer_pin_empty))
                    pins.forEach { pin ->
                        key(pin.fingerprint) {
                            HorizontalDivider()
                            Text(pin.label, style = MaterialTheme.typography.titleSmall)
                            SelectionContainer { Text(displayFingerprint(pin.fingerprint),
                                style = MaterialTheme.typography.bodySmall) }
                            Text(stringResource(R.string.peer_pin_saved), style = MaterialTheme.typography.labelSmall)
                            TextButton(onClick = { remove = pin }) { Text(stringResource(R.string.peer_pin_remove)) }
                        }
                    }
                    if (pins.isNotEmpty()) {
                        HorizontalDivider()
                        PeerProofPanel(server, root, credential, own, pins, lifecycle)
                    }
                    PeerTlsPanel(credential, own, pins, lifecycle)
                    if (pins.isNotEmpty()) {
                        PeerRelayPanel(server, root, credential, own, pins, lifecycle)
                    }
                    if (pins.size < limit) {
                        OutlinedTextField(label, { label = it.take(60) },
                            label = { Text(stringResource(R.string.peer_pin_label)) },
                            modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(draft, { draft = it.take(256) },
                            label = { Text(stringResource(R.string.peer_pin_fingerprint)) },
                            modifier = Modifier.fillMaxWidth(), minLines = 2,
                            isError = draft.isNotBlank() && normalized == own)
                        if (draft.isNotBlank() && normalized == own) Text(stringResource(R.string.peer_pin_self),
                            color = MaterialTheme.colorScheme.error)
                        Button(onClick = { candidate = PeerPin(normalized, label.trim()) },
                            enabled = canAdd, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.peer_pin_add))
                        }
                    }
                }
            }
        }
        candidate?.let { pin ->
            AlertDialog(onDismissRequest = { candidate = null },
                title = { Text(stringResource(R.string.peer_pin_confirm_title)) },
                text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.peer_pin_confirm_help))
                    Text(pin.label)
                    SelectionContainer { Text(displayFingerprint(pin.fingerprint)) }
                } },
                confirmButton = { TextButton(onClick = {
                    val updated = pins + pin
                    if (savePins(prefs, scope, updated)) {
                        pins = updated
                        draft = ""
                        label = ""
                    } else failed = true
                    candidate = null
                }) { Text(stringResource(R.string.peer_pin_confirm)) } },
                dismissButton = { TextButton(onClick = { candidate = null }) { Text(stringResource(R.string.close)) } })
        }
        remove?.let { pin ->
            AlertDialog(onDismissRequest = { remove = null },
                title = { Text(stringResource(R.string.peer_pin_remove)) },
                text = { Text(stringResource(R.string.peer_pin_remove_help)) },
                confirmButton = { TextButton(onClick = {
                    val updated = pins.filterNot { it.fingerprint == pin.fingerprint }
                    if (savePins(prefs, scope, updated)) pins = updated else failed = true
                    remove = null
                }) { Text(stringResource(R.string.answer_yes)) } },
                dismissButton = { TextButton(onClick = { remove = null }) { Text(stringResource(R.string.answer_no)) } })
        }
    }
}
