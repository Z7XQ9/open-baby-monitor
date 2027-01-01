package io.github.z7xq9.openbabymonitor

import android.util.Base64
import java.io.IOException
import java.net.Proxy
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

// Outer WSS carries only inner TLS records. Never trust WSS as peer identity.
internal class PreviewSocket(server: String, root: String?, auth: PairingCredential,
    own: String, peer: String) {
    private val opened = CompletableDeferred<Unit>()
    private val closed = CompletableDeferred<Unit>()
    private val inbox = Channel<ByteArray>(8)
    private val client: OkHttpClient
    private val socket: WebSocket

    init {
        require(validServer(server))
        val builder = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(7, TimeUnit.SECONDS).pingInterval(10, TimeUnit.SECONDS)
        if (root != null) {
            val cert = rootCertificate(Base64.decode(root, Base64.DEFAULT))
            val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null, null)
                setCertificateEntry("monitor-root", cert)
            }
            val managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            managers.init(store)
            val manager = managers.trustManagers.filterIsInstance<X509TrustManager>().single()
            val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(manager), null) }
            builder.sslSocketFactory(tls.socketFactory, manager)
        }
        client = builder.build()
        val request = Request.Builder().url(server.trimEnd('/') + "/api/v1/camera-preview-ws")
            .header("Authorization", "Bearer " + auth.token)
            .header("X-OBM-From", own).header("X-OBM-To", peer).build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened.complete(Unit)
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (bytes.size !in 1..32768 || !inbox.trySend(bytes.toByteArray()).isSuccess) {
                    fail(IOException("Preview receive limit"))
                    webSocket.cancel()
                }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                fail(IOException("Unexpected preview text"))
                webSocket.cancel()
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                inbox.close(IOException("Preview closed"))
                webSocket.close(1000, null)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                fail(IOException("Preview closed"))
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                fail(if (response != null) PairingHttpError(response.code) else t)
            }
        })
    }

    private fun fail(error: Throwable) {
        opened.completeExceptionally(error)
        inbox.close(error)
        closed.complete(Unit)
    }

    suspend fun start() = withTimeout(10_000L) { opened.await() }

    // Sending does not wait for an HTTP reply. On read, suspend for a record
    // or return periodically so the inner TLS worker can check local policy.
    suspend fun exchange(bytes: ByteArray): ByteArray {
        require(bytes.size <= 32768)
        if (bytes.isNotEmpty()) {
            check(socket.queueSize() + bytes.size <= 65536L)
            check(socket.send(bytes.toByteString()))
            return inbox.tryReceive().let { result ->
                result.exceptionOrNull()?.let { throw it }
                result.getOrNull() ?: byteArrayOf()
            }
        }
        return withTimeoutOrNull(200L) { inbox.receive() } ?: byteArrayOf()
    }

    suspend fun finish() {
        socket.close(1000, null)
        withTimeoutOrNull(2000L) { closed.await() }
    }

    fun close() {
        socket.cancel()
        inbox.cancel()
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
    }
}
