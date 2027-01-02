package io.github.z7xq9.openbabymonitor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.SystemClock
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import org.json.JSONObject

/** Foreground-only finite JPEG trials in a separately pinned TLS 1.3 session. */
internal object RelayCameraTrial {
    private const val CHUNK = 4096
    private const val TOTAL = 12 * 1024 * 1024
    private const val REQUEST_LIMIT = 16000
    private val marker = "OBM-RELAY-CAMERA-V1".toByteArray(Charsets.US_ASCII)
    private val ack = "OBM-RELAY-CAMERA-READY-V1".toByteArray(Charsets.US_ASCII)
    private val previewMarker = "OBM-WS-PREVIEW-V4".toByteArray(Charsets.US_ASCII)
    private val previewAck = "OBM-WS-PREVIEW-READY-V4".toByteArray(Charsets.US_ASCII)

    suspend fun run(context: Context, server: String, root: String?, auth: PairingCredential,
        own: String, peer: String, allowed: () -> Boolean, trace: CameraTrial.Trace,
        onLive: suspend () -> Unit, onFrame: suspend (Bitmap, Int) -> Unit,
        preview: Boolean = false,
        onPreviewStats: suspend (Int, Double, Double) -> Unit = { _, _, _ -> }): PeerTlsTest.Result =
        withContext(Dispatchers.IO) {
            coroutineScope {
                require(auth.role in listOf("child", "parent"))
                val child = auth.role == "child"
                val frameCount = if (preview) CameraTrial.PREVIEW_FRAMES else CameraTrial.FRAMES
                val frameLimit = if (preview) CameraTrial.PREVIEW_MAX_BYTES else CameraTrial.MAX_BYTES
                // The preview uses full-sized TLS application inputs and
                // at most 32 KiB in flight before an authenticated receipt.
                // With TLS/framing overhead this remains below 64 KiB.
                val chunkSize = if (preview) 16384 else CHUNK
                val window = if (preview) 2 * chunkSize else CHUNK
                val modeMarker = if (preview) previewMarker else marker
                val modeAck = if (preview) previewAck else ack
                // Preview packs the 8-byte header with the first payload.
                // Intermediate receipts bound the window; the final frame
                // receipt alone confirms its final bytes and decode.
                fun partSize(offset: Int, length: Int): Int =
                    minOf(if (preview && offset == 0) chunkSize - 8 else chunkSize, length - offset)
                fun receiptDue(offset: Int, length: Int): Boolean =
                    if (preview) offset < length && (offset + 8) % window == 0
                    else offset == length || offset % window == 0
                val started = SystemClock.elapsedRealtime()
                val deadline = AtomicLong(started + 45_000L)
                val resources = CameraTrial.Resources()
                fun permitted(): Boolean = allowed() && (!child ||
                    context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED ||
                    trace.deny("CAMERA_PERMISSION")) &&
                    (SystemClock.elapsedRealtime() < deadline.get() || trace.deny("RELAY_TIMEOUT"))
                suspend fun gate() {
                    currentCoroutineContext().ensureActive()
                    check(permitted())
                }
                val guard = launch(Dispatchers.IO) {
                    try {
                        while (permitted()) delay(100)
                    } finally { resources.close() }
                }
                try {
                    gate()
                    trace.stage = CameraTrial.Stage.IDENTITY
                    val tls = PeerTlsTest.context(own, peer, localAllowed = ::permitted)
                    val engine = tls.createSSLEngine().apply {
                        useClientMode = !child
                        enabledProtocols = arrayOf("TLSv1.3")
                        if (child) needClientAuth = true
                    }
                    val nonce = ByteArray(32).apply { SecureRandom().nextBytes(this) }
                        .joinToString("") { String.format(Locale.ROOT, "%02X", it.toInt() and 255) }
                    val https: ServerHttpsSession? = null
                    var httpCount = 0
                    var httpMillis = 0L
                    suspend fun call(payload: JSONObject): JSONObject {
                        gate()
                        val before = SystemClock.elapsedRealtime()
                        val response = requestPairing(server, root, "camera-relay-test", auth.token,
                            payload = payload, httpsSession = https)
                        gate()
                        // Exclude join wait and TLS handshake from live stats;
                        // only the time inside actual HTTPS calls is counted.
                        httpCount++
                        httpMillis += SystemClock.elapsedRealtime() - before
                        return response
                    }
                    trace.stage = CameraTrial.Stage.WAIT_PEER
                    var session: String? = null
                    var seq = 0
                    var sent = 0
                    var received = 0
                    var channel: AudioRelayChannel? = null
                    var ws: PreviewSocket? = null
                    try {
                        if (preview) {
                            ws = PreviewSocket(server, root, auth, own, peer)
                            requireNotNull(ws).start()
                        } else while (session == null) {
                            val response = call(JSONObject().put("op", "join").put("nonce", nonce)
                                .put("from", own).put("to", peer))
                            if (!response.isNull("session")) {
                                session = response.getString("session")
                                require(session.matches(Regex("[0-9a-f]{32}")))
                            } else delay(500)
                        }
                        val matched = if (preview) "" else requireNotNull(session)
                        val encoder = Base64.getEncoder()
                        val decoder = Base64.getDecoder()
                        val link = AudioRelayChannel(engine, exchange = { bytes ->
                            require(bytes.size <= 32768 && seq < REQUEST_LIMIT)
                            sent += bytes.size
                            require(sent <= TOTAL)
                            val data = if (preview) {
                                seq++
                                requireNotNull(ws).exchange(bytes)
                            } else {
                                val response = call(JSONObject().put("op", "exchange").put("nonce", nonce)
                                    .put("session", matched).put("seq", seq)
                                    .put("data", encoder.encodeToString(bytes)))
                                require(response.getInt("seq") == seq++)
                                val encoded = response.getString("data")
                                require(encoded.length <= 43692)
                                decoder.decode(encoded).also {
                                    require(it.size <= 32768 && encoder.encodeToString(it) == encoded)
                                }
                            }
                            received += data.size
                            require(received <= TOTAL)
                            data
                        }, permitted = ::permitted, verify = {
                            PeerTlsTest.verifySessionIdentity(engine.session, own, peer)
                        }, maxPlainBytes = chunkSize, pollDelayMs = if (preview) 10L else 35L)
                        channel = link
                        trace.stage = CameraTrial.Stage.TLS
                        val result = link.start()
                        trace.stage = CameraTrial.Stage.MODE
                        if (child) {
                            link.send(modeMarker)
                            val response = ByteArray(modeAck.size)
                            link.receive(response)
                            require(response.contentEquals(modeAck))
                        } else {
                            val response = ByteArray(modeMarker.size)
                            link.receive(response)
                            require(response.contentEquals(modeMarker))
                            link.send(modeAck)
                        }
                        deadline.set(minOf(started + 110_000L, SystemClock.elapsedRealtime() + 85_000L))
                        gate()
                        httpCount = 0
                        httpMillis = 0L
                        onLive()
                        suspend fun sendInt(value: Int) = link.send(ByteBuffer.allocate(4).putInt(value).array())
                        suspend fun readInt(): Int {
                            val bytes = ByteArray(4)
                            link.receive(bytes)
                            return ByteBuffer.wrap(bytes).int
                        }
                        if (child) {
                            CameraTrial.capture(context, resources, ::permitted, trace, preview = preview,
                                onPreviewStats = onPreviewStats) { bytes, number ->
                                trace.stage = CameraTrial.Stage.FRAME_SEND
                                gate()
                                require(bytes.size in 1..frameLimit)
                                var offset = 0
                                if (preview) {
                                    val first = partSize(0, bytes.size)
                                    val packet = ByteBuffer.allocate(8 + first)
                                        .putInt(number).putInt(bytes.size).put(bytes, 0, first).array()
                                    try { link.send(packet) } finally { packet.fill(0) }
                                    offset = first
                                } else {
                                    sendInt(number)
                                    sendInt(bytes.size)
                                }
                                while (offset < bytes.size) {
                                    val end = offset + partSize(offset, bytes.size)
                                    val part = bytes.copyOfRange(offset, end)
                                    try { link.send(part) } finally { part.fill(0) }
                                    offset = end
                                    if (receiptDue(offset, bytes.size)) require(readInt() == offset)
                                }
                                trace.stage = CameraTrial.Stage.FRAME_ACK
                                require(readInt() == number)
                            }
                        } else {
                            repeat(frameCount) { index ->
                                trace.stage = CameraTrial.Stage.FRAME_RECEIVE
                                gate()
                                require(readInt() == index + 1)
                                val length = readInt()
                                require(length in 1..frameLimit)
                                val bytes = ByteArray(length)
                                try {
                                    var offset = 0
                                    while (offset < length) {
                                        val part = ByteArray(partSize(offset, length))
                                        try {
                                            link.receive(part)
                                            part.copyInto(bytes, offset)
                                            offset += part.size
                                        } finally { part.fill(0) }
                                        if (receiptDue(offset, length)) sendInt(offset)
                                    }
                                    trace.stage = CameraTrial.Stage.FRAME_DECODE
                                    gate()
                                    val bitmap = CameraTrial.decode(bytes)
                                    gate()
                                    onFrame(bitmap, index + 1)
                                    gate()
                                    trace.stage = CameraTrial.Stage.FRAME_ACK
                                    sendInt(index + 1)
                                } finally { bytes.fill(0) }
                            }
                        }
                        gate()
                        if (preview) {
                            // Final encrypted confirmation before closing.
                            if (child) sendInt(0) else require(readInt() == 0)
                            requireNotNull(ws).finish()
                        }
                        trace.stage = CameraTrial.Stage.COMPLETE
                        result
                    } finally {
                        ws?.close()
                        if (channel != null) channel.close() else engine.closeOutbound()
                    }
                } finally {
                    guard.cancel()
                    resources.close()
                }
            }
        }
}
