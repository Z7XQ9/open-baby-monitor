package io.github.z7xq9.openbabymonitor

import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.net.Proxy
import java.net.SocketTimeoutException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.TrustManagerFactory

internal fun validServer(value: String): Boolean = try {
    val uri = URI(value)
    uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() &&
        uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
        (uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") &&
        (uri.port == -1 || uri.port in 1..65535)
} catch (_: Exception) { false }

internal fun InputStream.readBounded(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(4096)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        require(out.size() + count <= limit)
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}

internal fun normalizedFingerprint(value: String): String =
    value.filterNot { it == ':' || it.isWhitespace() }.uppercase(java.util.Locale.ROOT)

internal fun rootCertificate(bytes: ByteArray): X509Certificate {
    val certificates = CertificateFactory.getInstance("X.509")
        .generateCertificates(ByteArrayInputStream(bytes))
    require(certificates.size == 1)
    val cert = certificates.single() as X509Certificate
    require(cert.basicConstraints >= 0)
    require(cert.keyUsage?.getOrNull(5) != false)
    require(cert.subjectX500Principal == cert.issuerX500Principal)
    cert.verify(cert.publicKey)
    cert.checkValidity()
    return cert
}

internal fun certificateFingerprint(cert: X509Certificate): String =
    MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        .joinToString("") { "%02X".format(it.toInt() and 0xff) }

internal class FingerprintMismatch : Exception()

internal fun verifiedRoot(bytes: ByteArray, expected: String): String {
    val cert = rootCertificate(bytes)
    if (certificateFingerprint(cert) != normalizedFingerprint(expected)) {
        throw FingerprintMismatch()
    }
    return Base64.encodeToString(cert.encoded, Base64.NO_WRAP)
}

internal fun storedFingerprint(encoded: String): String = try {
    certificateFingerprint(rootCertificate(Base64.decode(encoded, Base64.DEFAULT)))
} catch (_: Exception) { "" }

internal data class HealthResult(val message: Int, val detail: String? = null, val success: Boolean = false)

// Reuse the same outer HTTPS TLS factory for one explicitly started relay
// run. Android can then reuse pooled connections; the inner peer TLS
// context and identity checks remain entirely separate.
internal class ServerHttpsSession(private val server: String, private val root: String?) {
    init { require(validServer(server)) }
    private val factory = if (root == null) null else {
        val certificate = rootCertificate(Base64.decode(root, Base64.DEFAULT))
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("monitor-root", certificate)
        }
        val managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        managers.init(store)
        SSLContext.getInstance("TLS").apply { init(null, managers.trustManagers, null) }.socketFactory
    }

    fun connection(address: String, ca: String?, path: String): HttpsURLConnection {
        require(address == server && ca == root)
        require(path.startsWith("/") && !path.startsWith("//"))
        val request = URI(server.trimEnd('/') + path).toURL()
            .openConnection(Proxy.NO_PROXY) as HttpsURLConnection
        try {
            factory?.let { request.sslSocketFactory = it }
            request.instanceFollowRedirects = false
            request.connectTimeout = 7000
            request.readTimeout = 7000
            request.useCaches = false
            request.setRequestProperty("Accept", "application/json")
            return request
        } catch (e: Exception) {
            request.disconnect()
            throw e
        }
    }
}

// One-off API requests retain their original per-call trust configuration.
internal fun secureConnection(server: String, root: String?, path: String): HttpsURLConnection =
    ServerHttpsSession(server, root).connection(server, root, path)

internal fun testHealth(server: String, root: String?): HealthResult {
    if (!validServer(server)) return HealthResult(R.string.invalid)
    var connection: HttpsURLConnection? = null
    return try {
        val request = secureConnection(server, root, "/health")
        connection = request
        request.requestMethod = "GET"
        val code = request.responseCode
        if (code != 200) {
            HealthResult(R.string.health_http_error, code.toString())
        } else {
            val body = request.inputStream.use { it.readBounded(8192) }.toString(Charsets.UTF_8)
            val json = JSONObject(body)
            val version = json.optString("version", "")
            if (json.optString("service") == "open-baby-monitor" &&
                json.optString("status") == "ok" && version.matches(Regex("[0-9A-Za-z.+-]{1,64}"))) {
                HealthResult(R.string.health_success, version, true)
            } else {
                HealthResult(R.string.health_bad_response)
            }
        }
    } catch (_: SSLException) {
        HealthResult(R.string.health_tls_error)
    } catch (_: java.security.GeneralSecurityException) {
        HealthResult(R.string.health_tls_error)
    } catch (_: SocketTimeoutException) {
        HealthResult(R.string.health_timeout)
    } catch (_: org.json.JSONException) {
        HealthResult(R.string.health_bad_response)
    } catch (_: IllegalArgumentException) {
        HealthResult(R.string.health_bad_response)
    } catch (_: Exception) {
        HealthResult(R.string.health_network_error)
    } finally {
        connection?.disconnect()
    }
}
