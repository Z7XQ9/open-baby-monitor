package io.github.z7xq9.openbabymonitor

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Locale

// Installation-scoped signing identity. Not a media key, bearer token, or
// evidence of peer authentication. No network or export of private material.
internal object DeviceIdentity {
    private const val PROVIDER = "AndroidKeyStore"
    private const val LEGACY_ALIAS = "open-baby-monitor.device-signing.p256.v1"
    private const val TLS_ALIAS = "open-baby-monitor.device-signing.p256.v2"

    private fun activeAlias(store: KeyStore): String =
        if (store.containsAlias(TLS_ALIAS)) TLS_ALIAS else LEGACY_ALIAS

    private fun generate(alias: String) {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER)
        generator.initialize(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                // TLS providers compute the digest before invoking opaque keys.
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_NONE)
                .setUserAuthenticationRequired(false)
                .build()
        )
        generator.generateKeyPair()
    }

    // Only invoked after explicit user confirmation. Keep the old key, never
    // silently rotate a pinned identity, and never export private material.
    @Synchronized
    fun upgradeForTls() {
        check(!AudioMonitorService.isBusy())
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        if (!store.containsAlias(TLS_ALIAS)) {
            require(store.containsAlias(LEGACY_ALIAS))
            generate(TLS_ALIAS)
        }
    }

    private fun testRawSignature(key: PrivateKey, publicKey: ECPublicKey, message: ByteArray): Boolean =
        runCatching {
            val digest = MessageDigest.getInstance("SHA-256").digest(message)
            val signature = Signature.getInstance("NONEwithECDSA").run {
                initSign(key)
                update(digest)
                sign()
            }
            Signature.getInstance(SIGNATURE).run {
                initVerify(publicKey)
                update(message)
                verify(signature)
            }
        }.getOrDefault(false)
    private const val SIGNATURE = "SHA256withECDSA"

    data class Report(val fingerprint: String, val hardwareBacked: Boolean?,
        val tlsSigning: Boolean, val legacy: Boolean)

    // Used only by the explicit TLS diagnostic. The key stays in Keystore.
    @Synchronized
    fun tlsKeyEntry(): KeyStore.PrivateKeyEntry {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        return store.getEntry(activeAlias(store), null) as? KeyStore.PrivateKeyEntry
            ?: error("Missing identity")
    }

    @Synchronized
    fun proofPublicKey(): ECPublicKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        return store.getCertificate(activeAlias(store))?.publicKey as? ECPublicKey
            ?: error("Missing identity")
    }

    @Synchronized
    fun signIdentityTest(message: ByteArray): ByteArray {
        require(message.size <= 350)
        require(message.toString(Charsets.US_ASCII).startsWith("OBM-IDENTITY-TEST-V1\n"))
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        val key = store.getKey(activeAlias(store), null) as? PrivateKey ?: error("Missing identity")
        return Signature.getInstance(SIGNATURE).run {
            initSign(key)
            update(message)
            sign()
        }
    }

    @Synchronized
    fun loadAndTest(): Report {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        if (!store.containsAlias(LEGACY_ALIAS) && !store.containsAlias(TLS_ALIAS)) {
            generate(TLS_ALIAS)
        }
        // Never silently replace an existing but unusable identity.
        val privateKey = store.getKey(activeAlias(store), null) as? PrivateKey
            ?: error("Missing signing key")
        val publicKey = store.getCertificate(activeAlias(store))?.publicKey as? ECPublicKey
            ?: error("Missing public key")
        require(publicKey.params.curve.field.fieldSize == 256)
        require(privateKey.encoded == null)

        val challenge = "OBM local identity self-test v1:".toByteArray(Charsets.UTF_8) +
            ByteArray(32).apply { SecureRandom().nextBytes(this) }
        val signature = Signature.getInstance(SIGNATURE).run {
            initSign(privateKey)
            update(challenge)
            sign()
        }
        fun verifies(message: ByteArray): Boolean = Signature.getInstance(SIGNATURE).run {
            initVerify(publicKey)
            update(message)
            verify(signature)
        }
        check(verifies(challenge))
        val modified = challenge.copyOf().apply {
            this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte()
        }
        check(!verifies(modified))

        // SHA-256 of DER SubjectPublicKeyInfo, not the Keystore certificate.
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(publicKey.encoded)
            .joinToString(":") { String.format(Locale.ROOT, "%02X", it.toInt() and 0xff) }
        @Suppress("DEPRECATION")
        val hardware = runCatching {
            KeyFactory.getInstance(privateKey.algorithm, PROVIDER)
                .getKeySpec(privateKey, KeyInfo::class.java).isInsideSecureHardware
        }.getOrNull()
        val raw = testRawSignature(privateKey, publicKey, challenge)
        return Report(fingerprint, hardware, raw, activeAlias(store) == LEGACY_ALIAS)
    }
}
