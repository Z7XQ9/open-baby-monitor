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
internal data class PeerPin(val fingerprint: String, val label: String, val allowed: Boolean = false,
    val parentId: String? = null)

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
        // Legacy pins are identity expectations only, not permission grants.
        val allowed = if (record.has("allowed")) {
            val value = record.get("allowed")
            require(value is Boolean)
            value
        } else false
        val parentId = if (record.isNull("parent_id")) null else record.getString("parent_id")
        require(parentId == null || parentId.matches(Regex("[0-9a-f]{32}")))
        PeerPin(fingerprint, label, allowed, parentId)
    }.also {
        require(it.map { pin -> pin.fingerprint }.distinct().size == it.size)
        val linked = it.mapNotNull { pin -> pin.parentId }
        require(linked.distinct().size == linked.size)
    }
}

private fun savePins(prefs: SharedPreferences, scope: String, pins: List<PeerPin>): Boolean {
    val array = JSONArray()
    pins.forEach { pin ->
        array.put(org.json.JSONObject().put("fingerprint", pin.fingerprint)
            .put("label", pin.label).put("allowed", pin.allowed)
            .put("parent_id", pin.parentId ?: org.json.JSONObject.NULL))
    }
    // A user action must not claim persistence if writing to disk fails.
    return prefs.edit().putString("peer_pin_scope", scope)
        .putString("peer_pins", array.toString()).commit()
}

// Roster links are user-confirmed local associations, not server assertions.
internal fun currentChildPins(prefs: SharedPreferences, server: String, root: String?,
    credential: PairingCredential?, own: String?): List<PeerPin> {
    if (credential?.role != "child" || own == null ||
        readCredential(prefs, server, root) != credential) return emptyList()
    return loadPins(prefs, pinScope(credential, own))
}

internal fun editChildPins(prefs: SharedPreferences, server: String, root: String?,
    credential: PairingCredential?, own: String?, change: (List<PeerPin>) -> List<PeerPin>): Boolean {
    return try {
        require(credential?.role == "child" && own != null)
        require(readCredential(prefs, server, root) == credential)
        val scope = pinScope(requireNotNull(credential), requireNotNull(own))
        val updated = change(loadPins(prefs, scope))
        savePins(prefs, scope, updated)
    } catch (_: Exception) { false }
}

// Block all identities before asking the server to revoke all parents.
// Clearing the pins also removes any local roster links.
internal fun revokeAllLocalPeers(prefs: SharedPreferences): Boolean =
    prefs.edit().remove("peer_pin_scope").remove("peer_pins").commit()

// Read the current device-local decision, not a server response or a UI
// snapshot. Missing/invalid state, a changed pairing, or a stale pin scope
// denies permission. Call from the transport at authentication and data gates.
internal fun locallyAllowedPeer(prefs: SharedPreferences, server: String, root: String?,
    credential: PairingCredential, own: String, peer: String): Boolean = try {
    credential.role == "child" && readCredential(prefs, server, root) == credential &&
        loadPins(prefs, pinScope(credential, own)).any { it.fingerprint == peer && it.allowed }
} catch (_: Exception) { false }

// Audio trial is more restrictive than the older identity-only diagnostics.
internal fun audioPeerAllowed(prefs: SharedPreferences, server: String, root: String?,
    credential: PairingCredential, own: String, peer: String): Boolean = try {
    readCredential(prefs, server, root) == credential &&
        loadPins(prefs, pinScope(credential, own)).any {
            it.fingerprint == peer && (credential.role == "parent" ||
                (credential.role == "child" && it.allowed && it.parentId != null))
        }
} catch (_: Exception) { false }

@Composable
internal fun PeerIdentityPanel(prefs: SharedPreferences, credential: PairingCredential?,
    identity: IdentityState, server: String, root: String?, lifecycle: Lifecycle,
    audioRoster: ParentRoster, audioAccessPending: Boolean,
    onPrepareAudio: (String, String) -> Boolean) {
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
        DisposableEffect(prefs, scope) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
                if (changed == null || changed == "peer_pins" || changed == "peer_pin_scope") {
                    val updated = runCatching { loadPins(prefs, scope) }
                    pins = updated.getOrDefault(emptyList())
                    failed = updated.isFailure
                }
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        val child = credential.role == "child"
        val permittedPins = if (child) pins.filter { it.allowed } else pins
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
                            if (child) {
                                Row(Modifier.fillMaxWidth(),
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Text(stringResource(if (pin.allowed) R.string.local_peer_allowed
                                        else R.string.local_peer_blocked), modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = pin.allowed, onCheckedChange = { allowed ->
                                        val updated = pins.map {
                                            if (it.fingerprint == pin.fingerprint) it.copy(allowed = allowed) else it
                                        }
                                        if (savePins(prefs, scope, updated)) pins = updated else failed = true
                                    })
                                }
                                Text(stringResource(if (pin.parentId == null) R.string.local_peer_help
                                    else R.string.local_peer_linked_help), style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { remove = pin }) { Text(stringResource(R.string.peer_pin_remove)) }
                        }
                    }
                    AudioTrialPanel(credential, own, pins, lifecycle,
                        localAllowed = { peer ->
                            audioPeerAllowed(prefs, server, root, credential, own, peer)
                        }, roster = audioRoster, accessPending = audioAccessPending,
                        onPrepareAudio = onPrepareAudio, server = server, root = root)
                    CameraTrialPanel(credential, own,
                        if (child) permittedPins.filter { it.parentId != null } else pins, lifecycle,
                        localAllowed = { peer -> audioPeerAllowed(prefs, server, root, credential, own, peer) },
                        server = server, root = root)
                    if (permittedPins.isNotEmpty()) {
                        HorizontalDivider()
                        PeerProofPanel(server, root, credential, own, permittedPins, lifecycle)
                    }
                    PeerTlsPanel(credential, own, permittedPins, lifecycle,
                        localAllowed = { peer -> !child || locallyAllowedPeer(prefs, server, root, credential, own, peer) })
                    if (pins.isNotEmpty()) {
                        PeerRelayPanel(server, root, credential, own, pins, lifecycle,
                            localAllowed = { peer -> !child || locallyAllowedPeer(prefs, server, root, credential, own, peer) })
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
