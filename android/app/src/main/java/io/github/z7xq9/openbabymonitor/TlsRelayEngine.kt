package io.github.z7xq9.openbabymonitor

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLException

// Emitted only if the TLS provider rejects a deliberately altered complete
// ciphertext record in the unwrap call that received it.
internal class CorruptedTlsRecordRejected(cause: SSLException) : Exception(cause)

// Drives standard JSSE TLS records over a bounded ordered byte relay.
// This is a finite diagnostic, not a media protocol. No custom cryptography.
internal class TlsRelayEngine(private val engine: SSLEngine,
    private val corruptRecord: Boolean = false,
    private val verify: (SSLSession) -> Unit) {
    private var injected = false
    private val incoming = ByteBuffer.allocate(262144)
    private val packet = ByteBuffer.allocate(32768)
    private val plaintext = ByteBuffer.allocate(65536)
    private val challenge = ByteArray(32).apply { SecureRandom().nextBytes(this) }
    private var outgoing = ByteBuffer.wrap(challenge)
    private var echoQueued = false
    private var authenticated = false
    private val received = java.io.ByteArrayOutputStream(64)

    fun begin() {
        engine.beginHandshake()
    }

    fun feed(bytes: ByteArray) {
        require(bytes.size <= 32768 && incoming.remaining() >= bytes.size)
        incoming.put(bytes)
    }

    data class Progress(val bytes: ByteArray = byteArrayOf(), val complete: Boolean = false,
        val advanced: Boolean = false)

    private fun authenticate() {
        if (!authenticated) {
            verify(engine.session)
            authenticated = true
        }
    }

    private fun checkResult(result: SSLEngineResult) {
        require(result.status != SSLEngineResult.Status.CLOSED)
        require(result.status != SSLEngineResult.Status.BUFFER_OVERFLOW)
        if (result.handshakeStatus == SSLEngineResult.HandshakeStatus.FINISHED) authenticate()
    }

    private fun wrap(data: ByteBuffer): Progress {
        packet.clear()
        val r = engine.wrap(data, packet)
        checkResult(r)
        require(r.status == SSLEngineResult.Status.OK)
        packet.flip()
        val bytes = ByteArray(packet.remaining()).also { packet.get(it) }
        return Progress(bytes, advanced = r.bytesConsumed() > 0 || bytes.isNotEmpty() ||
            r.handshakeStatus == SSLEngineResult.HandshakeStatus.FINISHED)
    }

    private fun unwrap(): Progress {
        incoming.flip()
        plaintext.clear()
        // Negative diagnostic only: after authentication, flip one byte of
        // a complete encrypted TLS record, leaving its header intact.
        // May be encrypted application data or a post-handshake message.
        var changed = false
        if (corruptRecord && !injected && authenticated && incoming.remaining() >= 5 &&
            (incoming.get(0).toInt() and 255) == 23) {
            val length = ((incoming.get(3).toInt() and 255) shl 8) or
                (incoming.get(4).toInt() and 255)
            if (length in 17..16640 && incoming.remaining() >= 5 + length) {
                val index = 4 + length
                incoming.put(index, (incoming.get(index).toInt() xor 1).toByte())
                injected = true
                changed = true
            }
        }
        val r = try {
            engine.unwrap(incoming, plaintext)
        } catch (e: SSLException) {
            if (changed) throw CorruptedTlsRecordRejected(e)
            throw e
        } finally { incoming.compact() }
        checkResult(r)
        plaintext.flip()
        if (plaintext.hasRemaining()) {
            require(authenticated)
            require(received.size() + plaintext.remaining() <= 64)
            val bytes = ByteArray(plaintext.remaining()).also { plaintext.get(it) }
            received.write(bytes)
        }
        return Progress(advanced = r.bytesConsumed() > 0 || r.bytesProduced() > 0 ||
            r.handshakeStatus == SSLEngineResult.HandshakeStatus.FINISHED)
    }

    // One finite step. The caller must relay every produced record before
    // invoking step again or reporting success.
    fun step(): Progress {
        val status = engine.handshakeStatus
        return when (status) {
            SSLEngineResult.HandshakeStatus.NEED_TASK -> {
                var worked = false
                while (true) {
                    val task = engine.delegatedTask ?: break
                    task.run()
                    worked = true
                }
                check(worked)
                Progress(advanced = true)
            }
            SSLEngineResult.HandshakeStatus.NEED_WRAP -> wrap(ByteBuffer.allocate(0))
            SSLEngineResult.HandshakeStatus.NEED_UNWRAP -> if (incoming.position() > 0) unwrap() else Progress()
            SSLEngineResult.HandshakeStatus.FINISHED,
            SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING -> {
                authenticate()
                if (!outgoing.hasRemaining() && received.size() >= 32 && !echoQueued) {
                    outgoing = ByteBuffer.wrap(received.toByteArray().copyOfRange(0, 32))
                    echoQueued = true
                }
                if (outgoing.hasRemaining()) wrap(outgoing)
                else if (echoQueued && received.size() == 64) {
                    require(challenge.contentEquals(received.toByteArray().copyOfRange(32, 64)))
                    Progress(complete = true)
                } else if (incoming.position() > 0) unwrap()
                else Progress()
            }
            // Some providers expose NEED_UNWRAP_AGAIN (including TLS 1.3).
            else -> if (status.name == "NEED_UNWRAP_AGAIN") unwrap() else error("Unknown TLS state")
        }
    }
}
