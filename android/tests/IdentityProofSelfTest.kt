package io.github.z7xq9.openbabymonitor

import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec

// Run with kotlinc IdentityProof.kt IdentityProofSelfTest.kt -include-runtime -d proof-test.jar
// Then java -jar proof-test.jar (no Android or third-party dependency).
fun main() {
    val generator = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }
    val child = generator.generateKeyPair()
    val parent = generator.generateKeyPair()
    val c = IdentityProof.fingerprint(child.public.encoded)
    val p = IdentityProof.fingerprint(parent.public.encoded)
    val cn = "A".repeat(64)
    val pn = "B".repeat(64)
    val msg = IdentityProof.message("answer", "parent", p, c, pn, cn)
    val sig = IdentityProof.encode(Signature.getInstance("SHA256withECDSA").run {
        initSign(parent.private)
        update(msg)
        sign()
    })
    val pub = IdentityProof.pinnedKey(IdentityProof.encode(parent.public.encoded), p, child.public as ECPublicKey)
    check(IdentityProof.verify(pub, msg, sig))
    check(!IdentityProof.verify(pub, IdentityProof.message("answer", "parent", p, c, pn, "C".repeat(64)), sig))
    check(!IdentityProof.verify(pub, IdentityProof.message("offer", "parent", p, c, pn), sig))
    check(!IdentityProof.verify(pub, IdentityProof.message("answer", "child", c, p, cn, pn), sig))
    check(runCatching { IdentityProof.pinnedKey(IdentityProof.encode(child.public.encoded), p, pub) }.isFailure)
    check(!IdentityProof.verify(child.public as ECPublicKey, msg, sig))
    println("Identity proof tests passed: valid signature, stale challenge, domain, role, substitution.")
}
