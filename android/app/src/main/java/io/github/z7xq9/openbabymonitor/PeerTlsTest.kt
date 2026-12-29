package io.github.z7xq9.openbabymonitor

import android.os.SystemClock
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509KeyManager
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// Diagnostic on a private IPv4 LAN only. Never used for media, signaling,
// server HTTPS, or global Android trust configuration.
internal object PeerTlsTest {
    const val PORT = 38443
    private const val ALIAS = "obm-peer-test"
    private const val PROTOCOL = "TLSv1.3"

    data class Result(val protocol: String, val cipher: String)
    enum class Stage { IDENTITY, LISTEN, WAIT, CONNECT, HANDSHAKE, ECHO }
    class Failure(val stage: Stage, val type: String) : Exception()

    private inline fun <T> step(stage: Stage, operation: () -> T): T {
        try {
            return operation()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Report only a bounded stage and exception class, never messages,
            // credentials, certificates, payloads, or network stack traces.
            throw Failure(stage, e.javaClass.simpleName)
        }
    }

    fun privateAddress(value: String): Inet4Address? {
        val fields = value.trim().split(".")
        if (fields.size != 4) return null
        val numbers = fields.map {
            if (!it.matches(Regex("0|[1-9][0-9]{0,2}"))) return null
            it.toInt().takeIf { n -> n in 0..255 } ?: return null
        }
        val a = numbers[0]
        val b = numbers[1]
        if (!(a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168))) return null
        if (numbers[3] == 255) return null
        return InetAddress.getByAddress(numbers.map { it.toByte() }.toByteArray()) as? Inet4Address
    }

    private fun context(own: String, peer: String): SSLContext {
        require(own.matches(Regex("[0-9A-F]{64}")) && peer.matches(Regex("[0-9A-F]{64}")) && own != peer)
        val entry = DeviceIdentity.tlsKeyEntry()
        val certificate = entry.certificate as X509Certificate
        require(IdentityProof.fingerprint(certificate.publicKey.encoded) == own)
        val chain = arrayOf(certificate)
        // Explicit single EC identity for this connection. No export or copying
        // of the private key. The provider performs CertificateVerify.
        val keys = object : X509KeyManager {
            private fun supports(type: String?) = type == "EC" || type?.startsWith("EC_") == true
            override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? =
                if (supports(keyType)) arrayOf(ALIAS) else null
            override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? =
                if (supports(keyType)) arrayOf(ALIAS) else null
            override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?,
                socket: Socket?): String? = if (keyType?.any { supports(it) } == true) ALIAS else null
            override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?,
                socket: Socket?): String? = if (supports(keyType)) ALIAS else null
            override fun getCertificateChain(alias: String?): Array<X509Certificate>? =
                if (alias == ALIAS) chain.copyOf() else null
            override fun getPrivateKey(alias: String?): PrivateKey? =
                if (alias == ALIAS) entry.privateKey else null
        }
        val trust = object : X509TrustManager {
            private fun check(certificates: Array<out X509Certificate>?) {
                try {
                    require(certificates != null && certificates.size == 1)
                    val cert = certificates[0]
                    cert.checkValidity()
                    // Exact SPKI pin AND matching P-256 parameters. Trust is
                    // established out of band, not by a CA or server roster.
                    IdentityProof.pinnedKey(IdentityProof.encode(cert.publicKey.encoded),
                        peer, certificate.publicKey as java.security.interfaces.ECPublicKey)
                } catch (_: Exception) {
                    throw CertificateException("Peer identity rejected")
                }
            }
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        // A fresh context per explicit test prevents using a cached session
        // from a previous test. Never fall back to older TLS or unpinned trust.
        return SSLContext.getInstance(PROTOCOL).apply {
            init(arrayOf<KeyManager>(keys), arrayOf<TrustManager>(trust), SecureRandom())
        }
    }

    private fun verifySession(socket: SSLSocket, own: String, peer: String): Result {
        socket.soTimeout = 7000
        socket.startHandshake()
        val session = socket.session
        require(session.protocol == PROTOCOL)
        require(session.cipherSuite in setOf("TLS_AES_128_GCM_SHA256",
            "TLS_AES_256_GCM_SHA384", "TLS_CHACHA20_POLY1305_SHA256"))
        require(IdentityProof.fingerprint(session.peerCertificates.first().publicKey.encoded) == peer)
        require(IdentityProof.fingerprint(session.localCertificates.first().publicKey.encoded) == own)
        return Result(session.protocol, session.cipherSuite)
    }

    suspend fun listen(address: Inet4Address, own: String, peer: String): Result = withContext(Dispatchers.IO) {
        require(privateAddress(address.hostAddress.orEmpty()) == address)
        val context = step(Stage.IDENTITY) { context(own, peer) }
        val deadline = SystemClock.elapsedRealtime() + 60_000
        step(Stage.LISTEN) { context.serverSocketFactory.createServerSocket() as SSLServerSocket }.use { listener ->
            step(Stage.LISTEN) {
                listener.enabledProtocols = arrayOf(PROTOCOL)
                listener.needClientAuth = true
                listener.soTimeout = 500
                listener.bind(InetSocketAddress(address, PORT), 1)
            }
            var accepted: SSLSocket? = null
            while (accepted == null) {
                ensureActive()
                if (SystemClock.elapsedRealtime() >= deadline) throw Failure(Stage.WAIT, "SocketTimeoutException")
                try {
                    accepted = listener.accept() as SSLSocket
                } catch (_: SocketTimeoutException) { }
                catch (e: Exception) { throw Failure(Stage.LISTEN, e.javaClass.simpleName) }
            }
            accepted.use { socket ->
                ensureActive()
                require(socket.inetAddress is Inet4Address &&
                    privateAddress(socket.inetAddress.hostAddress.orEmpty()) != null)
                socket.enabledProtocols = arrayOf(PROTOCOL)
                socket.useClientMode = false
                socket.needClientAuth = true
                val result = step(Stage.HANDSHAKE) { verifySession(socket, own, peer) }
                ensureActive()
                step(Stage.ECHO) {
                    // Only 32 random diagnostic bytes inside mutually authenticated TLS.
                    val bytes = ByteArray(32)
                    DataInputStream(socket.inputStream).readFully(bytes)
                    ensureActive()
                    DataOutputStream(socket.outputStream).apply { write(bytes); flush() }
                }
                result
            }
        }
    }

    suspend fun connect(address: Inet4Address, own: String, peer: String): Result = withContext(Dispatchers.IO) {
        require(privateAddress(address.hostAddress.orEmpty()) == address)
        val context = step(Stage.IDENTITY) { context(own, peer) }
        Socket().use { raw ->
            step(Stage.CONNECT) { raw.connect(InetSocketAddress(address, PORT), 7000) }
            step(Stage.HANDSHAKE) {
                context.socketFactory.createSocket(raw, address.hostAddress, PORT, true) as SSLSocket
            }.use { socket ->
                socket.enabledProtocols = arrayOf(PROTOCOL)
                socket.useClientMode = true
                val result = step(Stage.HANDSHAKE) { verifySession(socket, own, peer) }
                ensureActive()
                step(Stage.ECHO) {
                    val challenge = ByteArray(32).apply { SecureRandom().nextBytes(this) }
                    DataOutputStream(socket.outputStream).apply { write(challenge); flush() }
                    val reply = ByteArray(32)
                    DataInputStream(socket.inputStream).readFully(reply)
                    require(challenge.contentEquals(reply))
                }
                result
            }
        }
    }
}
