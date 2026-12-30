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

private suspend fun relayTest(server: String, root: String?, auth: PairingCredential,
    own: String, peer: String): PeerTlsTest.Result = withContext(Dispatchers.IO) {
    val context = PeerTlsTest.context(own, peer)
    val engine = context.createSSLEngine()
    engine.useClientMode = auth.role == "parent"
    engine.enabledProtocols = arrayOf("TLSv1.3")
    if (auth.role == "child") engine.needClientAuth = true
    var result: PeerTlsTest.Result? = null
    val driver = TlsRelayEngine(engine) { result = PeerTlsTest.verifySessionIdentity(it, own, peer) }
    val nonce = ByteArray(32).apply { SecureRandom().nextBytes(this) }
        .joinToString("") { String.format(Locale.ROOT, "%02X", it.toInt() and 0xff) }
    val deadline = SystemClock.elapsedRealtime() + 90_000L
    fun timeCheck() {
        check(SystemClock.elapsedRealtime() < deadline) { "Relay timeout" }
    }
    suspend fun call(body: JSONObject): JSONObject {
        ensureActive()
        timeCheck()
        val reply = requestPairing(server, root, "tls-relay-test", auth.token, payload = body)
        ensureActive()
        timeCheck()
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
            require(++iterations <= 2000)
            val progress = driver.step()
            if (progress.bytes.isNotEmpty()) exchange(progress.bytes)
            if (progress.complete) return@withContext requireNotNull(result)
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
        var result by remember { mutableStateOf<PeerTlsTest.Result?>(null) }
        var failure by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(running) {
            val pin = running ?: return@LaunchedEffect
            try {
                result = relayTest(server, root, credential, own, pin.fingerprint)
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
            OutlinedButton(onClick = {
                failure = null
                result = null
                running = pin
            }, enabled = foreground && running == null && validServer(server),
                modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.relay_tls_start, pin.label))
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
        failure?.let {
            Text(stringResource(R.string.relay_tls_failed), color = MaterialTheme.colorScheme.error)
            SelectionContainer { Text(it, style = MaterialTheme.typography.labelSmall) }
        }
    }
}
