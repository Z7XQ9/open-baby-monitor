package io.github.z7xq9.openbabymonitor

import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Locale

// Diagnostic proof of key possession only. No session key, channel binding,
// transport authentication, or permission to stream is derived from this.
internal object IdentityProof {
    private val hex = Regex("[0-9A-F]{64}")
    private val blob = Regex("[A-Za-z0-9+/]{1,256}={0,2}")

    fun fingerprint(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { String.format(Locale.ROOT, "%02X", it.toInt() and 0xff) }

    fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    fun decode(value: String): ByteArray {
        require(blob.matches(value))
        return Base64.getDecoder().decode(value).also { require(encode(it) == value) }
    }

    fun message(kind: String, role: String, from: String, to: String, nonce: String,
        peerNonce: String? = null): ByteArray {
        require(role == "child" || role == "parent")
        require(hex.matches(from) && hex.matches(to) && from != to && hex.matches(nonce))
        require((kind == "offer" && peerNonce == null) ||
            (kind == "answer" && peerNonce != null && hex.matches(peerNonce)))
        return listOf("OBM-IDENTITY-TEST-V1", kind, role, from, to, nonce, peerNonce ?: "")
            .joinToString("\n").toByteArray(Charsets.US_ASCII)
    }

    fun pinnedKey(encoded: String, expected: String, localKey: ECPublicKey): ECPublicKey {
        val bytes = decode(encoded)
        require(fingerprint(bytes) == expected)
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes)) as ECPublicKey
        require(key.encoded.contentEquals(bytes))
        val a = key.params
        val b = localKey.params
        require(a.curve == b.curve && a.generator == b.generator &&
            a.order == b.order && a.cofactor == b.cofactor)
        return key
    }

    fun verify(key: ECPublicKey, message: ByteArray, signature: String): Boolean =
        Signature.getInstance("SHA256withECDSA").run {
            initVerify(key)
            update(message)
            verify(decode(signature))
        }
}
