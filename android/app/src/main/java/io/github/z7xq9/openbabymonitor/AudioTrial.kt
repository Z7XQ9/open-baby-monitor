package io.github.z7xq9.openbabymonitor

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.SystemClock
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Foreground-only, single-peer, 15-second LAN audio experiment.
// No recording, server relay, plaintext fallback or background service.
internal object AudioTrial {
    const val PORT = 38444
    private const val RATE = 16000
    private const val SAMPLES = 320
    private const val FRAMES = 750
    private const val MARKER = "OBM-AUDIO-TRIAL-V1"
    private const val ACK = 0x4F424D31
    private const val PROTOCOL = "TLSv1.3"

    // A watchdog closes blocking socket I/O on cancellation or local revocation.
    // Once closed, this owner refuses all new sockets, including accept races.
    private class Sockets : Closeable {
        private val items = mutableListOf<Closeable>()
        private var closed = false
        @Synchronized fun <T : Closeable> add(item: T): T {
            if (closed) {
                runCatching { item.close() }
                error("Audio trial closed")
            }
            items.add(item)
            return item
        }
        override fun close() {
            val closing = synchronized(this) {
                closed = true
                items.toList().also { items.clear() }
            }
            // Close the underlying TCP socket first on the client. A normal
            // TLS close can itself block on an unresponsive peer.
            closing.forEach { runCatching { it.close() } }
        }
    }

    suspend fun run(child: Boolean, address: Inet4Address, own: String, peer: String,
        allowed: () -> Boolean, onLive: suspend () -> Unit): PeerTlsTest.Result =
        withContext(Dispatchers.IO) {
            coroutineScope {
                require(PeerTlsTest.privateAddress(address.hostAddress.orEmpty()) == address)
                check(allowed())
                val deadline = SystemClock.elapsedRealtime() + 85_000L
                val sockets = Sockets()
                val guard = launch(Dispatchers.IO) {
                    try {
                        while (allowed() && SystemClock.elapsedRealtime() < deadline) delay(100)
                    } finally {
                        sockets.close()
                    }
                }
                try {
                    val context = PeerTlsTest.context(own, peer, localAllowed = allowed)
                    ensureActive()
                    check(allowed())
                    val socket = if (child) {
                        val listener = sockets.add(context.serverSocketFactory.createServerSocket() as SSLServerSocket)
                        listener.enabledProtocols = arrayOf(PROTOCOL)
                        listener.needClientAuth = true
                        listener.soTimeout = 500
                        listener.bind(InetSocketAddress(address, PORT), 1)
                        val waitUntil = SystemClock.elapsedRealtime() + 60_000L
                        var accepted: SSLSocket? = null
                        while (accepted == null) {
                            ensureActive()
                            check(allowed())
                            if (SystemClock.elapsedRealtime() >= waitUntil) throw SocketTimeoutException()
                            try {
                                accepted = sockets.add(listener.accept() as SSLSocket)
                            } catch (_: SocketTimeoutException) { }
                        }
                        listener.close()
                        require(PeerTlsTest.privateAddress(accepted.inetAddress.hostAddress.orEmpty()) != null)
                        accepted.useClientMode = false
                        accepted.needClientAuth = true
                        accepted
                    } else {
                        val raw = sockets.add(Socket())
                        raw.connect(InetSocketAddress(address, PORT), 7000)
                        sockets.add(context.socketFactory.createSocket(raw, address.hostAddress, PORT, true) as SSLSocket)
                            .apply { useClientMode = true }
                    }
                    socket.enabledProtocols = arrayOf(PROTOCOL)
                    socket.soTimeout = 7000
                    socket.startHandshake()
                    val result = PeerTlsTest.verifySessionIdentity(socket.session, own, peer)
                    ensureActive()
                    check(allowed())
                    val input = DataInputStream(socket.inputStream)
                    val output = DataOutputStream(socket.outputStream)
                    // Explicit application-mode agreement inside authenticated TLS.
                    // No microphone access or playback before both sides agree.
                    if (child) {
                        output.writeUTF(MARKER)
                        output.flush()
                        require(input.readInt() == ACK)
                    } else {
                        require(input.readUTF() == MARKER)
                        output.writeInt(ACK)
                        output.flush()
                    }
                    socket.soTimeout = 3000
                    val liveDeadline = SystemClock.elapsedRealtime() + 23_000L
                    fun permitted(): Boolean =
                        allowed() && SystemClock.elapsedRealtime() < liveDeadline
                    ensureActive()
                    check(permitted())
                    onLive()
                    if (child) capture(FRAMES, ::permitted) { bytes ->
                        output.write(bytes)
                        output.flush()
                    } else play(FRAMES, ::permitted) { bytes -> input.readFully(bytes) }
                    ensureActive()
                    check(permitted())
                    if (child) require(input.readInt() == ACK)
                    else { output.writeInt(ACK); output.flush() }
                    check(permitted())
                    result
                } finally {
                    guard.cancel()
                    sockets.close()
                }
            }
        }

    @SuppressLint("MissingPermission")
    internal suspend fun capture(frameCount: Int?, allowed: () -> Boolean,
        send: suspend (ByteArray) -> Unit) = coroutineScope {
        require(frameCount == null || frameCount in 1..3000)
        val minimum = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        require(minimum > 0)
        check(allowed())
        val record = AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.MIC)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(minimum * 2, SAMPLES * 4))
            .build()
        val samples = ShortArray(SAMPLES)
        val bytes = ByteArray(SAMPLES * 2)
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED)
            ensureActive()
            check(allowed())
            record.startRecording()
            check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            var remaining = frameCount
            while (remaining == null || remaining > 0) {
                remaining = remaining?.minus(1)
                var filled = 0
                while (filled < SAMPLES) {
                    ensureActive()
                    check(allowed())
                    val read = record.read(samples, filled, SAMPLES - filled, AudioRecord.READ_NON_BLOCKING)
                    check(read >= 0)
                    if (read == 0) delay(5) else filled += read
                }
                for (i in samples.indices) {
                    val sample = samples[i].toInt()
                    bytes[i * 2] = sample.toByte()
                    bytes[i * 2 + 1] = (sample shr 8).toByte()
                }
                ensureActive()
                check(allowed())
                send(bytes)
            }
        } finally {
            samples.fill(0)
            bytes.fill(0)
            runCatching { record.stop() }
            record.release()
        }
    }

    internal suspend fun play(frameCount: Int?, allowed: () -> Boolean,
        audible: () -> Boolean = { true },
        receive: suspend (ByteArray) -> Unit) = coroutineScope {
        require(frameCount == null || frameCount in 1..3000)
        val minimum = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        require(minimum > 0)
        check(allowed())
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(minimum * 2, SAMPLES * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        val samples = ShortArray(SAMPLES)
        val bytes = ByteArray(SAMPLES * 2)
        try {
            check(track.state == AudioTrack.STATE_INITIALIZED)
            ensureActive()
            check(allowed())
            var volume = if (audible()) 1f else 0f
            check(track.setVolume(volume) == AudioTrack.SUCCESS)
            track.play()
            var remaining = frameCount
            while (remaining == null || remaining > 0) {
                remaining = remaining?.minus(1)
                ensureActive()
                check(allowed())
                receive(bytes)
                val desired = if (audible()) 1f else 0f
                if (volume != desired) {
                    check(track.setVolume(desired) == AudioTrack.SUCCESS)
                    volume = desired
                }
                for (i in samples.indices) {
                    samples[i] = if (volume == 0f) 0 else ((bytes[i * 2].toInt() and 255) or
                        (bytes[i * 2 + 1].toInt() shl 8)).toShort()
                }
                var written = 0
                while (written < SAMPLES) {
                    ensureActive()
                    check(allowed())
                    val n = track.write(samples, written, SAMPLES - written, AudioTrack.WRITE_NON_BLOCKING)
                    check(n >= 0)
                    if (n == 0) delay(5) else written += n
                }
            }
            val drainUntil = SystemClock.elapsedRealtime() + 2000L
            while (frameCount != null && track.playbackHeadPosition < frameCount * SAMPLES) {
                ensureActive()
                check(allowed() && SystemClock.elapsedRealtime() < drainUntil)
                delay(10)
            }
        } finally {
            samples.fill(0)
            bytes.fill(0)
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            track.release()
        }
    }
}
