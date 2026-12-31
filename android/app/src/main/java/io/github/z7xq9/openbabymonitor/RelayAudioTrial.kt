package io.github.z7xq9.openbabymonitor

import android.os.SystemClock
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

// Ordered, finite JSSE TLS stream over the server's opaque byte mailbox.
// One coroutine owns the engine; only TLS records cross the HTTPS boundary.
private class AudioRelayChannel(
    private val engine: SSLEngine,
    private val exchange: suspend (ByteArray) -> ByteArray,
    private val permitted: () -> Boolean,
    private val verify: () -> PeerTlsTest.Result
) {
    private val incoming = ByteBuffer.allocate(131072)
    private val packet = ByteBuffer.allocate(32768)
    private val plain = ByteBuffer.allocate(65536)
    private var authenticated: PeerTlsTest.Result? = null
    private var steps = 0

    private suspend fun gate() {
        currentCoroutineContext().ensureActive()
        check(permitted())
        check(++steps <= 24000)
    }

    private fun authenticate() {
        if (authenticated == null) {
            check(permitted())
            authenticated = verify()
        }
    }

    private fun validate(r: SSLEngineResult) {
        check(r.status == SSLEngineResult.Status.OK ||
            r.status == SSLEngineResult.Status.BUFFER_UNDERFLOW)
        if (r.handshakeStatus == SSLEngineResult.HandshakeStatus.FINISHED) authenticate()
    }

    private suspend fun transfer(data: ByteArray) {
        gate()
        val bytes = exchange(data)
        gate()
        require(bytes.size <= 32768 && incoming.remaining() >= bytes.size)
        incoming.put(bytes)
    }

    private suspend fun wrap(src: ByteBuffer) {
        gate()
        packet.clear()
        val r = engine.wrap(src, packet)
        validate(r)
        check(r.status == SSLEngineResult.Status.OK)
        packet.flip()
        if (packet.hasRemaining()) {
            val encrypted = ByteArray(packet.remaining())
            packet.get(encrypted)
            transfer(encrypted)
        } else check(r.bytesConsumed() > 0 ||
            r.handshakeStatus != SSLEngineResult.HandshakeStatus.NEED_WRAP)
    }

    private suspend fun unwrap(force: Boolean = false) {
        gate()
        if (incoming.position() == 0 && !force) {
            transfer(byteArrayOf())
            if (incoming.position() == 0) delay(35)
            return
        }
        incoming.flip()
        val before = plain.position()
        val r = try { engine.unwrap(incoming, plain) } finally { incoming.compact() }
        validate(r)
        if (plain.position() != before) check(authenticated != null && permitted())
        if (r.bytesConsumed() == 0 && r.bytesProduced() == 0 &&
            r.handshakeStatus != SSLEngineResult.HandshakeStatus.NEED_TASK &&
            r.handshakeStatus != SSLEngineResult.HandshakeStatus.NEED_WRAP &&
            r.handshakeStatus.name != "NEED_UNWRAP_AGAIN") {
            transfer(byteArrayOf())
            delay(35)
        }
    }

    private suspend fun finishHandshake() {
        while (true) {
            gate()
            val status = engine.handshakeStatus
            when (status) {
                SSLEngineResult.HandshakeStatus.NEED_TASK -> {
                    var didWork = false
                    while (true) {
                        gate()
                        val task = engine.delegatedTask ?: break
                        task.run()
                        didWork = true
                    }
                    check(didWork)
                }
                SSLEngineResult.HandshakeStatus.NEED_WRAP -> wrap(ByteBuffer.allocate(0))
                SSLEngineResult.HandshakeStatus.NEED_UNWRAP -> unwrap()
                SSLEngineResult.HandshakeStatus.FINISHED,
                SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING -> {
                    authenticate()
                    return
                }
                else -> if (status.name == "NEED_UNWRAP_AGAIN") unwrap(true)
                    else error("Unknown TLS state")
            }
        }
    }

    suspend fun start(): PeerTlsTest.Result {
        gate()
        engine.beginHandshake()
        finishHandshake()
        return requireNotNull(authenticated)
    }

    suspend fun send(bytes: ByteArray) {
        require(bytes.size in 1..4096)
        check(authenticated != null)
        val src = ByteBuffer.wrap(bytes)
        while (src.hasRemaining()) {
            finishHandshake()
            wrap(src)
        }
        gate()
    }

    suspend fun receive(bytes: ByteArray) {
        require(bytes.size in 1..4096)
        check(authenticated != null)
        while (plain.position() < bytes.size) {
            finishHandshake()
            if (plain.position() < bytes.size) unwrap()
        }
        gate()
        plain.flip()
        plain.get(bytes)
        plain.compact()
    }

    fun close() {
        // Wipe locally buffered plaintext; do not send application bytes on close.
        plain.array().fill(0)
        engine.closeOutbound()
    }
}

// Control messages are application framing inside mutually authenticated TLS,
// not a new encryption protocol. Only an authenticated peer can request stop.
internal data class RelayAudioOutcome(val result: PeerTlsTest.Result, val stopped: Boolean)
private class ConfirmedAudioStop : Exception()

internal object RelayAudioTrial {
    private const val FRAMES = 3000 // Sixty seconds of 16 kHz mono PCM.
    private const val STOP = -1
    private const val STOP_ACK = -2
    private const val ACK_BATCHES = 5 // Authenticated receipt every 500 ms of audio.
    const val STALL_MS = 3000L
    private const val FRAME_BYTES = 640
    private const val BATCH_FRAMES = 5
    private const val TOTAL_LIMIT = 2097152
    private val marker = "OBM-RELAY-AUDIO-V3".toByteArray(Charsets.US_ASCII)
    private val ack = "OBM-RELAY-READY-V3".toByteArray(Charsets.US_ASCII)
    private val done = "OBM-RELAY-DONE-V3".toByteArray(Charsets.US_ASCII)

    suspend fun run(server: String, root: String?, auth: PairingCredential, own: String,
        peer: String, allowed: () -> Boolean, onLive: suspend () -> Unit,
        onProgress: () -> Unit, stopRequested: () -> Boolean,
        joinTimeoutMs: Long = 40_000L,
        overallDeadline: Long = Long.MAX_VALUE): RelayAudioOutcome =
        withContext(Dispatchers.IO) {
            require(auth.role == "child" || auth.role == "parent")
            val child = auth.role == "child"
            val start = SystemClock.elapsedRealtime()
            require(joinTimeoutMs in 1..40_000L)
            var deadline = minOf(start + joinTimeoutMs, overallDeadline)
            var lastProgress = 0L
            fun progress() {
                lastProgress = SystemClock.elapsedRealtime()
                onProgress()
            }
            fun permitted(): Boolean {
                val now = SystemClock.elapsedRealtime()
                return allowed() && now < deadline &&
                    (lastProgress == 0L || now - lastProgress < STALL_MS)
            }
            suspend fun gate() {
                currentCoroutineContext().ensureActive()
                check(permitted())
            }
            gate()
            val context = PeerTlsTest.context(own, peer, localAllowed = ::permitted)
            val engine = context.createSSLEngine().apply {
                useClientMode = !child
                enabledProtocols = arrayOf("TLSv1.3")
                if (child) needClientAuth = true
            }
            val nonce = ByteArray(32).apply { SecureRandom().nextBytes(this) }
                .joinToString("") { String.format(Locale.ROOT, "%02X", it.toInt() and 255) }
            suspend fun call(payload: JSONObject): JSONObject {
                gate()
                val response = requestPairing(server, root, "audio-relay-test", auth.token, payload = payload)
                gate()
                return response
            }
            var session: String? = null
            var seq = 0
            var sent = 0
            var received = 0
            val encoder = Base64.getEncoder()
            val decoder = Base64.getDecoder()
            var channel: AudioRelayChannel? = null
            try {
                while (session == null) {
                    val response = call(JSONObject().put("op", "join").put("nonce", nonce)
                        .put("from", own).put("to", peer))
                    if (!response.isNull("session")) {
                        session = response.getString("session")
                        require(session.matches(Regex("[0-9a-f]{32}")))
                    } else delay(500)
                }
                val matched = requireNotNull(session)
                val link = AudioRelayChannel(engine, exchange = { bytes ->
                    require(bytes.size <= 32768)
                    sent += bytes.size
                    require(sent <= TOTAL_LIMIT && seq < 4000)
                    val response = call(JSONObject().put("op", "exchange").put("nonce", nonce)
                        .put("session", matched).put("seq", seq)
                        .put("data", encoder.encodeToString(bytes)))
                    require(response.getInt("seq") == seq++)
                    val encoded = response.getString("data")
                    require(encoded.length <= 43692)
                    val incoming = decoder.decode(encoded)
                    require(incoming.size <= 32768 && encoder.encodeToString(incoming) == encoded)
                    received += incoming.size
                    require(received <= TOTAL_LIMIT)
                    incoming
                }, permitted = ::permitted, verify = {
                    PeerTlsTest.verifySessionIdentity(engine.session, own, peer)
                })
                channel = link
                val result = link.start()
                // Explicit version and direction agreement inside mutual TLS.
                // Neither the old direct test nor identity diagnostic has this marker.
                if (child) {
                    link.send(marker)
                    val response = ByteArray(ack.size)
                    link.receive(response)
                    require(response.contentEquals(ack))
                } else {
                    val response = ByteArray(marker.size)
                    link.receive(response)
                    require(response.contentEquals(marker))
                    link.send(ack)
                }
                deadline = minOf(overallDeadline, start + 115_000L, SystemClock.elapsedRealtime() + 75_000L)
                gate()
                // Arm the stall deadline at authenticated mode agreement, but
                // report progress to the UI only for actual audio/receipts.
                lastProgress = SystemClock.elapsedRealtime()
                onLive()
                val batch = ByteArray(FRAME_BYTES * BATCH_FRAMES)
                // Keep the existing 2 MiB server cap. One byte per 100 ms
                // batch distinguishes PCM from a child-initiated stop.
                val wireBatch = ByteArray(batch.size + 1)
                val header = ByteArray(1)
                suspend fun sendControl(value: Int) = link.send(ByteBuffer.allocate(4).putInt(value).array())
                suspend fun receiveControl(): Int {
                    val bytes = ByteArray(4)
                    link.receive(bytes)
                    return ByteBuffer.wrap(bytes).int
                }
                try {
                    var index = 0
                    var batches = 0
                    if (child) {
                        AudioTrial.capture(FRAMES, ::permitted) { frame ->
                            gate()
                            require(frame.size == FRAME_BYTES)
                            frame.copyInto(batch, index * FRAME_BYTES)
                            index++
                            if (index == BATCH_FRAMES) {
                                if (stopRequested()) {
                                    // Stop takes precedence over sending this batch.
                                    link.send(byteArrayOf(0))
                                    require(receiveControl() == STOP_ACK)
                                    throw ConfirmedAudioStop()
                                }
                                wireBatch[0] = 1
                                batch.copyInto(wireBatch, 1)
                                link.send(wireBatch)
                                wireBatch.fill(0)
                                batch.fill(0)
                                index = 0
                                batches++
                                if (batches % ACK_BATCHES == 0) {
                                    val receipt = receiveControl()
                                    if (receipt == STOP) {
                                        sendControl(STOP_ACK)
                                        throw ConfirmedAudioStop()
                                    }
                                    require(receipt == batches)
                                    progress()
                                }
                            }
                        }
                        check(index == 0)
                        val response = ByteArray(done.size)
                        link.receive(response)
                        require(response.contentEquals(done))
                    } else {
                        AudioTrial.play(FRAMES, ::permitted) { frame ->
                            gate()
                            require(frame.size == FRAME_BYTES)
                            if (index == 0) {
                                link.receive(header)
                                when (header[0].toInt()) {
                                    0 -> {
                                        sendControl(STOP_ACK)
                                        throw ConfirmedAudioStop()
                                    }
                                    1 -> link.receive(batch)
                                    else -> error("Invalid audio frame")
                                }
                                batches++
                                progress()
                                if (batches % ACK_BATCHES == 0) {
                                    if (stopRequested()) {
                                        sendControl(STOP)
                                        require(receiveControl() == STOP_ACK)
                                        throw ConfirmedAudioStop()
                                    }
                                    sendControl(batches)
                                }
                            }
                            batch.copyInto(frame, 0, index * FRAME_BYTES, (index + 1) * FRAME_BYTES)
                            index = (index + 1) % BATCH_FRAMES
                        }
                        link.send(done)
                    }
                    gate()
                    check(batches == FRAMES / BATCH_FRAMES)
                    RelayAudioOutcome(result, stopped = false)
                } catch (_: ConfirmedAudioStop) {
                    gate()
                    RelayAudioOutcome(result, stopped = true)
                } finally {
                    batch.fill(0)
                    wireBatch.fill(0)
                    header.fill(0)
                }
            } finally {
                if (channel != null) channel.close() else engine.closeOutbound()
            }
        }
}
