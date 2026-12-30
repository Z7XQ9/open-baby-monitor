package io.github.z7xq9.openbabymonitor

import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale

private enum class RelayMode { NORMAL, WRONG_PIN, CORRUPT_RECORD, LOCAL_BLOCK }
private data class RelayRun(val pin: PeerPin, val mode: RelayMode)
private data class RelayOutcome(val result: PeerTlsTest.Result? = null, val rejected: Boolean = false)

private fun wrongPin(own: String, peer: String): String {
    // Change the expected fingerprint for this run only. Routing still uses
    // the real peer fingerprint, so the certificate actually reaches TLS.
    return listOf('0', '1', '2').map { it + peer.drop(1) }
        .first { it != own && it != peer }
}

private suspend fun relayTest(server: String, root: String?, auth: PairingCredential,
    own: String, peer: String, mode: RelayMode, localAllowed: () -> Boolean): RelayOutcome = withContext(Dispatchers.IO) {
    val blockedTest = mode == RelayMode.LOCAL_BLOCK
    require(!blockedTest || auth.role == "child")
    // Blocked diagnostic may run the TLS handshake only. It must not pass
    // authentication or send application bytes. All normal child runs must
    // have current local permission before joining and throughout the exchange.
    fun policyCheck() {
        check(if (blockedTest) !localAllowed() else localAllowed())
    }
    policyCheck()
    val expected = if (mode == RelayMode.WRONG_PIN) wrongPin(own, peer) else peer
    var pinRejected = false
    var accessRejected = false
    val context = PeerTlsTest.context(own, expected,
        onPinRejected = { pinRejected = true },
        localAllowed = { !blockedTest && localAllowed() },
        onAccessRejected = { accessRejected = true })
    val engine = context.createSSLEngine()
    engine.useClientMode = auth.role == "parent"
    engine.enabledProtocols = arrayOf("TLSv1.3")
    if (auth.role == "child") engine.needClientAuth = true
    var result: PeerTlsTest.Result? = null
    val driver = TlsRelayEngine(engine, corruptRecord = mode == RelayMode.CORRUPT_RECORD) {
        check(!blockedTest && localAllowed())
        result = PeerTlsTest.verifySessionIdentity(it, own, expected)
    }
    val nonce = ByteArray(32).apply { SecureRandom().nextBytes(this) }
        .joinToString("") { String.format(Locale.ROOT, "%02X", it.toInt() and 0xff) }
    val deadline = SystemClock.elapsedRealtime() + 90_000L
    fun timeCheck() {
        check(SystemClock.elapsedRealtime() < deadline) { "Relay timeout" }
    }
    suspend fun call(body: JSONObject): JSONObject {
        ensureActive()
        timeCheck()
        policyCheck()
        val reply = requestPairing(server, root, "tls-relay-test", auth.token, payload = body)
        ensureActive()
        timeCheck()
        policyCheck()
        return reply
    }
    var session: String? = null
    while (session == null) {
        val response = call(JSONObject().put("op", "join").put("nonce", nonce)
            .put("from", own).put("to", peer))
        if (!response.isNull("session")) {
            session = response.getString("session")
            require(session.matches(Regex("[0-9a-f]{32}")))
        } else delay(500)
    }
    val matched = session
    var sequence = 0
    var sent = 0
    var received = 0
    var iterations = 0
    suspend fun exchange(bytes: ByteArray) {
        require(bytes.size <= 32768)
        sent += bytes.size
        require(sent <= 131072 && sequence < 600)
        val reply = call(JSONObject().put("op", "exchange").put("nonce", nonce)
            .put("session", matched).put("seq", sequence)
            .put("data", Base64.getEncoder().encodeToString(bytes)))
        require(reply.getInt("seq") == sequence++)
        val encoded = reply.getString("data")
        require(encoded.length <= 43692)
        val incoming = Base64.getDecoder().decode(encoded)
        require(Base64.getEncoder().encodeToString(incoming) == encoded && incoming.size <= 32768)
        received += incoming.size
        require(received <= 131072)
        driver.feed(incoming)
    }
    try {
        driver.begin()
        while (true) {
            ensureActive()
            timeCheck()
            policyCheck()
            require(++iterations <= 2000)
            val progress = try {
                driver.step()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (mode == RelayMode.WRONG_PIN && pinRejected &&
                    generateSequence<Throwable>(e) { it.cause }.take(8).any {
                        it is javax.net.ssl.SSLException || it is java.security.cert.CertificateException
                    }) return@withContext RelayOutcome(rejected = true)
                if (blockedTest && accessRejected && !localAllowed() &&
                    generateSequence<Throwable>(e) { it.cause }.take(8).any {
                        it is javax.net.ssl.SSLException || it is java.security.cert.CertificateException
                    }) return@withContext RelayOutcome(rejected = true)
                if (mode == RelayMode.CORRUPT_RECORD && e is CorruptedTlsRecordRejected)
                    return@withContext RelayOutcome(rejected = true)
                throw e
            }
            if (progress.bytes.isNotEmpty()) exchange(progress.bytes)
            if (progress.complete) {
                check(!blockedTest)
                policyCheck()
                return@withContext RelayOutcome(result = requireNotNull(result))
            }
            if (!progress.advanced) {
                exchange(byteArrayOf())
                delay(200)
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("Unexpected TLS exit")
    } finally {
        engine.closeOutbound()
    }
}

@Composable
internal fun PeerRelayPanel(server: String, root: String?, credential: PairingCredential,
    own: String, pins: List<PeerPin>, lifecycle: Lifecycle,
    localAllowed: (String) -> Boolean) {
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
        var running by remember { mutableStateOf<RelayRun?>(null) }
        var result by remember { mutableStateOf<PeerTlsTest.Result?>(null) }
        var negativeResult by remember { mutableStateOf<Pair<RelayMode, Boolean>?>(null) }
        var failure by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(running) {
            val run = running ?: return@LaunchedEffect
            try {
                val outcome = relayTest(server, root, credential, own, run.pin.fingerprint, run.mode) {
                    localAllowed(run.pin.fingerprint)
                }
                if (run.mode == RelayMode.NORMAL) result = requireNotNull(outcome.result)
                else negativeResult = run.mode to outcome.rejected
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = generateSequence<Throwable>(e) { it.cause }.take(5)
                    .joinToString(" → ") { it.javaClass.simpleName } +
                    (if (e is PairingHttpError) " · HTTP " + e.status else "")
            } finally {
                running = null
            }
        }
        HorizontalDivider()
        Text(stringResource(R.string.relay_tls_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.relay_tls_help), style = MaterialTheme.typography.bodySmall)
        if (Build.VERSION.SDK_INT < 29) Text(stringResource(R.string.tls_peer_unsupported))
        else pins.forEach { pin ->
            val locallyBlocked = credential.role == "child" && !pin.allowed
            OutlinedButton(onClick = {
                failure = null
                result = null
                negativeResult = null
                running = RelayRun(pin, if (locallyBlocked) RelayMode.LOCAL_BLOCK else RelayMode.NORMAL)
            }, enabled = foreground && running == null && validServer(server),
                modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (locallyBlocked) R.string.local_peer_test_block
                    else R.string.relay_tls_start, pin.label))
            }
            // Only the parent injects a fault; the child uses the ordinary
            // diagnostic. No production transport or saved pin is altered.
            if (credential.role == "parent") {
                Text(stringResource(R.string.relay_negative_help), style = MaterialTheme.typography.bodySmall)
                for (mode in listOf(RelayMode.WRONG_PIN, RelayMode.CORRUPT_RECORD)) {
                    OutlinedButton(onClick = {
                        failure = null
                        result = null
                        negativeResult = null
                        running = RelayRun(pin, mode)
                    }, enabled = foreground && running == null && validServer(server),
                        modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (mode == RelayMode.WRONG_PIN)
                            R.string.relay_wrong_pin else R.string.relay_corrupt_record))
                    }
                }
            }
        }
        if (running != null) {
            CircularProgressIndicator(Modifier.size(24.dp))
            Text(stringResource(R.string.relay_tls_wait))
            TextButton(onClick = { running = null }) { Text(stringResource(R.string.close)) }
        }
        result?.let {
            Text(stringResource(R.string.relay_tls_pass), color = MaterialTheme.colorScheme.primary)
            Text(it.protocol + " · " + it.cipher, style = MaterialTheme.typography.bodySmall)
        }
        negativeResult?.let { (mode, rejected) ->
            Text(stringResource(if (!rejected) R.string.relay_negative_unexpected
                else when (mode) {
                    RelayMode.WRONG_PIN -> R.string.relay_wrong_pin_pass
                    RelayMode.CORRUPT_RECORD -> R.string.relay_corrupt_record_pass
                    RelayMode.LOCAL_BLOCK -> R.string.local_peer_block_pass
                    RelayMode.NORMAL -> R.string.relay_negative_unexpected
                }),
                color = if (rejected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        }
        failure?.let {
            Text(stringResource(R.string.relay_tls_failed), color = MaterialTheme.colorScheme.error)
            SelectionContainer { Text(it, style = MaterialTheme.typography.labelSmall) }
        }
    }
}
