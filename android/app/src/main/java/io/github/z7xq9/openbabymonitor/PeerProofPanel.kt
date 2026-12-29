package io.github.z7xq9.openbabymonitor

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Locale

private class InvalidPeerProof : Exception()

// Both users explicitly start the diagnostic. Only a pinned peer may be
// answered, and success requires a signature over the local fresh nonce.
// Results are ephemeral and must never authorize media.
private suspend fun exchangeProof(server: String, root: String?, auth: PairingCredential,
    own: String, peer: String): Boolean = withContext(Dispatchers.IO) {
    val key = DeviceIdentity.proofPublicKey()
    require(IdentityProof.fingerprint(key.encoded) == own)
    val nonce = ByteArray(32).apply { SecureRandom().nextBytes(this) }
        .joinToString("") { String.format(Locale.ROOT, "%02X", it.toInt() and 0xff) }
    val opposite = if (auth.role == "child") "parent" else "child"
    fun sign(kind: String, otherNonce: String? = null): String =
        IdentityProof.encode(DeviceIdentity.signIdentityTest(
            IdentityProof.message(kind, auth.role, own, peer, nonce, otherNonce)))
    val offer = sign("offer")
    var answerFor: String? = null
    var answer: String? = null
    val deadline = SystemClock.elapsedRealtime() + 90_000L
    withTimeoutOrNull(90_000L) {
        while (SystemClock.elapsedRealtime() < deadline) {
            val sentFor = answerFor
            val outgoing = JSONObject().put("role", auth.role).put("from", own).put("to", peer)
                .put("nonce", nonce).put("key", IdentityProof.encode(key.encoded)).put("offer", offer)
                .put("answer_for", answerFor ?: JSONObject.NULL).put("answer", answer ?: JSONObject.NULL)
            val reply = requestPairing(server, root, "identity-test", auth.token, payload = outgoing)
            if (SystemClock.elapsedRealtime() >= deadline) return@withTimeoutOrNull false
            if (!reply.isNull("peer")) {
                val remote = reply.getJSONObject("peer")
                val remoteNonce = try {
                    require(remote.getString("role") == opposite)
                    require(remote.getString("from") == peer && remote.getString("to") == own)
                    val value = remote.getString("nonce")
                    val publicKey = IdentityProof.pinnedKey(remote.getString("key"), peer, key)
                    require(IdentityProof.verify(publicKey,
                        IdentityProof.message("offer", opposite, peer, own, value), remote.getString("offer")))
                    // Old responses to other challenges are never accepted.
                    if (!remote.isNull("answer_for") && remote.getString("answer_for") == nonce) {
                        require(IdentityProof.verify(publicKey,
                            IdentityProof.message("answer", opposite, peer, own, value, nonce),
                            remote.getString("answer")))
                        // Our response must have reached the mailbox too, so
                        // the other phone can complete its own independent test.
                        if (sentFor == value) return@withTimeoutOrNull true
                    }
                    value
                } catch (_: Exception) {
                    throw InvalidPeerProof()
                }
                if (answerFor != remoteNonce) {
                    answerFor = remoteNonce
                    answer = sign("answer", remoteNonce)
                }
            }
            delay(1500L)
        }
        false
    } ?: false
}

@Composable
internal fun PeerProofPanel(server: String, root: String?, credential: PairingCredential,
    own: String, pins: List<PeerPin>, lifecycle: Lifecycle) {
    var foreground by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    key(server, root, credential, own, pins, foreground) {
        var running by remember { mutableStateOf<PeerPin?>(null) }
        var result by remember { mutableStateOf<Pair<String, Int>?>(null) }
        LaunchedEffect(running) {
            val target = running ?: return@LaunchedEffect
            try {
                val passed = exchangeProof(server, root, credential, own, target.fingerprint)
                result = target.fingerprint to if (passed) R.string.proof_pass else R.string.proof_timeout
            } catch (e: CancellationException) {
                throw e
            } catch (_: InvalidPeerProof) {
                result = target.fingerprint to R.string.proof_invalid
            } catch (_: Exception) {
                result = target.fingerprint to R.string.proof_failed
            } finally {
                running = null
            }
        }
        Text(stringResource(R.string.proof_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.proof_help), style = MaterialTheme.typography.bodySmall)
        pins.forEach { pin ->
            key(pin.fingerprint) {
                OutlinedButton(onClick = {
                    result = null
                    running = pin
                }, enabled = foreground && running == null && validServer(server),
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.proof_start, pin.label))
                }
                if (running?.fingerprint == pin.fingerprint) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Text(stringResource(R.string.proof_wait))
                    TextButton(onClick = { running = null; result = null }) {
                        Text(stringResource(R.string.close))
                    }
                }
                result?.takeIf { it.first == pin.fingerprint }?.let {
                    Text(stringResource(it.second), color = if (it.second == R.string.proof_pass)
                        MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
