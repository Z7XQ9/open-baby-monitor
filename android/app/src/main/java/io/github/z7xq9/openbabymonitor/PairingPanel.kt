package io.github.z7xq9.openbabymonitor

import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

private val codePattern = Regex("[0-9a-f]{32}")
private val tokenPattern = Regex("[0-9a-f]{64}")
internal data class PairingCredential(val role: String, val token: String)
internal class PairingHttpError(val status: Int) : Exception()

internal fun clearPairing(prefs: SharedPreferences) {
    clearPeerPins(prefs)
    prefs.edit().remove("pair_server").remove("pair_root")
        .remove("pair_role").remove("pair_token").apply()
}

internal fun readCredential(prefs: SharedPreferences, server: String, root: String?): PairingCredential? {
    if (prefs.getString("pair_server", null) != server ||
        prefs.getString("pair_root", null) != (root ?: "")) return null
    val token = prefs.getString("pair_token", null) ?: return null
    val role = prefs.getString("pair_role", null) ?: return null
    return if (tokenPattern.matches(token) && role in listOf("child", "parent"))
        PairingCredential(role, token) else null
}

internal fun requestPairing(server: String, root: String?, action: String,
    token: String? = null, code: String? = null, payload: JSONObject? = null,
    httpsSession: ServerHttpsSession? = null): JSONObject {
    require(action in listOf("enroll", "redeem", "invite", "status", "revoke-parents", "parent-access", "parent-manage", "leave", "identity-test", "tls-relay-test", "audio-relay-test", "audio-stream-test", "camera-relay-test"))
    val connection = httpsSession?.connection(server, root, "/api/v1/$action")
        ?: secureConnection(server, root, "/api/v1/$action")
    try {
        connection.requestMethod = if (action == "status") "GET" else "POST"
        if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
        if (action != "status") {
            val body = when {
                payload != null -> payload.toString().toByteArray(Charsets.UTF_8)
                code != null -> JSONObject().put("code", code).toString().toByteArray(Charsets.UTF_8)
                else -> byteArrayOf()
            }
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
        }
        val status = connection.responseCode
        if (status != 200) throw PairingHttpError(status)
        return JSONObject(connection.inputStream.use { it.readBounded(65536) }.toString(Charsets.UTF_8))
    } finally {
        connection.disconnect()
    }
}

@Composable
internal fun PairingPanel(prefs: SharedPreferences, server: String, root: String?) {
    key(server, root) {
        val scope = rememberCoroutineScope()
        var credential by remember { mutableStateOf(readCredential(prefs, server, root)) }
        var code by remember { mutableStateOf("") }
        var invite by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<Int?>(null) }
        var count by remember { mutableStateOf<Int?>(null) }
        var confirmRevoke by remember { mutableStateOf(false) }
        var confirmLeave by remember { mutableStateOf(false) }

        fun run(action: String) {
            if (busy || !validServer(server)) return
            val old = credential
            if (action == "revoke-parents" && !revokeAllLocalPeers(prefs)) {
                message = R.string.peer_pin_storage_failed
                return
            }
            val submitted = code.trim().lowercase(java.util.Locale.ROOT)
            busy = true
            message = null
            count = null
            if (action != "status") invite = ""
            scope.launch {
                try {
                    val response = withContext(Dispatchers.IO) {
                        requestPairing(server, root, action, old?.token,
                            if (action == "enroll" || action == "redeem") submitted else null)
                    }
                    when (action) {
                        "enroll", "redeem" -> {
                            val role = response.getString("role")
                            val token = response.getString("token")
                            require(role == if (action == "enroll") "child" else "parent")
                            require(tokenPattern.matches(token))
                            clearPeerPins(prefs)
                            prefs.edit().putString("pair_server", server).putString("pair_root", root ?: "")
                                .putString("pair_role", role).putString("pair_token", token).apply()
                            credential = PairingCredential(role, token)
                            code = ""
                            message = R.string.pair_success
                        }
                        "invite" -> {
                            invite = response.getString("code").also { require(codePattern.matches(it)) }
                            message = R.string.pair_invite_created
                        }
                        "status" -> {
                            require(response.getString("role") == old?.role)
                            if (old?.role == "child") count = response.getInt("parents")
                            message = R.string.pair_verified
                        }
                        "leave" -> {
                            require(response.getBoolean("revoked"))
                            clearPairing(prefs)
                            credential = null
                            code = ""
                            message = R.string.pair_left
                        }
                        "revoke-parents" -> {
                            require(response.getBoolean("revoked"))
                            count = 0
                            message = R.string.pair_revoked
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: PairingHttpError) {
                    message = when (e.status) {
                        401, 403 -> R.string.pair_denied
                        404 -> R.string.pair_api_missing
                        else -> R.string.pair_failed
                    }
                } catch (_: Exception) {
                    message = R.string.pair_failed
                } finally {
                    busy = false
                }
            }
        }

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.pair_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.pair_help), style = MaterialTheme.typography.bodySmall)
            if (!validServer(server)) {
                Text(stringResource(R.string.no_server))
            } else if (credential == null) {
                OutlinedTextField(value = code, onValueChange = { code = it.take(64) },
                    label = { Text(stringResource(R.string.pair_code)) },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    modifier = Modifier.fillMaxWidth(), enabled = !busy)
                val ready = !busy && codePattern.matches(code.trim().lowercase(java.util.Locale.ROOT))
                Button(onClick = { run("enroll") }, enabled = ready,
                    modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pair_enroll)) }
                OutlinedButton(onClick = { run("redeem") }, enabled = ready,
                    modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pair_redeem)) }
            } else {
                Text(stringResource(if (credential?.role == "child") R.string.pair_child else R.string.pair_parent))
                if (credential?.role == "child") {
                    Button(onClick = { run("invite") }, enabled = !busy,
                        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pair_invite)) }
                    if (invite.isNotEmpty()) {
                        SelectionContainer { Text(invite, style = MaterialTheme.typography.bodyLarge) }
                        Text(stringResource(R.string.pair_expiry), style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(onClick = { confirmRevoke = true }, enabled = !busy) {
                        Text(stringResource(R.string.pair_revoke))
                    }
                }
                OutlinedButton(onClick = { run("status") }, enabled = !busy) {
                    Text(stringResource(R.string.pair_check))
                }
                count?.let { Text(stringResource(R.string.pair_count, it)) }
                if (credential?.role == "parent") {
                    OutlinedButton(onClick = { confirmLeave = true }, enabled = !busy) {
                        Text(stringResource(R.string.pair_leave))
                    }
                } else {
                    TextButton(onClick = {
                        clearPairing(prefs)
                        credential = null
                        invite = ""
                        code = ""
                        count = null
                        message = null
                    }, enabled = !busy) { Text(stringResource(R.string.pair_forget)) }
                }
            }
            if (busy) CircularProgressIndicator(Modifier.size(24.dp))
            message?.let { Text(stringResource(it)) }
        }
        if (confirmLeave) {
            AlertDialog(onDismissRequest = { confirmLeave = false },
                title = { Text(stringResource(R.string.pair_leave)) },
                text = { Text(stringResource(R.string.pair_leave_detail)) },
                confirmButton = { TextButton(onClick = {
                    confirmLeave = false
                    run("leave")
                }) { Text(stringResource(R.string.answer_yes)) } },
                dismissButton = { TextButton(onClick = { confirmLeave = false }) {
                    Text(stringResource(R.string.answer_no))
                } })
        }
        if (confirmRevoke) {
            AlertDialog(onDismissRequest = { confirmRevoke = false },
                title = { Text(stringResource(R.string.pair_revoke)) },
                text = { Text(stringResource(R.string.pair_revoke_help)) },
                confirmButton = { TextButton(onClick = {
                    confirmRevoke = false
                    run("revoke-parents")
                }) { Text(stringResource(R.string.answer_yes)) } },
                dismissButton = { TextButton(onClick = { confirmRevoke = false }) {
                    Text(stringResource(R.string.answer_no))
                } })
        }
    }
}
