# Security architecture: endpoint identity and media confidentiality

Status: requirements and staged implementation, not a security guarantee.

## Threat model

Treat the signaling/relay server, its administrator, and peer discovery as potentially malicious.
HTTPS protects the client-to-server link, not media from that server. A signed server release
does not prove the running process is unchanged. The server may attempt to substitute keys,
inject devices, replay signaling, modify permissions, or deny service. Endpoint compromise
and physical access to unlocked phones are separate risks. The server can observe connection
metadata and deny service; availability and traffic anonymity are not guaranteed.

## Implemented in Android 0.0.49

- Per-installation P-256 signing identity held in Android Keystore, separate from bearer tokens
  and media encryption keys. Public fingerprint is SHA-256 of DER SubjectPublicKeyInfo.
- Key generated once on application startup, retrieved on later starts. A local random
  challenge is signed and verified, including rejection of an altered challenge.
- No network registration or transmission of keys, and no automatic replacement of an
  existing unusable key. Hardware protection is reported locally where available; it is
  not remote attestation. Keys may be lost on uninstall, data wipe or Keystore failure.

## Implemented in Android 0.0.50

- Manual out-of-band fingerprint pinning: the operator compares the complete SHA-256
  fingerprint displayed on the other device and explicitly confirms it locally.
- Pins are independent of the server roster and scoped to the current pairing credential
  and own public-key fingerprint. No automatic trust in server-supplied fingerprints.
  A child may pin multiple parents and a parent one child. Re-pairing resets pins.
- This is a preparatory trust anchor only. It does not establish possession of the
  corresponding private key, bind an authenticated session, or grant access to media.
  The later endpoint authorization layer must enforce local revocation independently
  of the server roster; removal of a pin and server access are separate operations today.
- Manual full fingerprints are a development workflow; production must use authenticated
  invitations or QR with explicit trusted out-of-band key binding.

## Implemented in Android 0.0.51 / server 0.0.6

Explicit two-device diagnostic of possession of pinned P-256 signing keys. Each device
generates a fresh 256-bit nonce; offers and answers have distinct domain-separated
messages including sender role, both fingerprints and sender nonce, with the receiver
nonce included in answers. Public keys are decoded and checked against the locally
pinned SHA-256 fingerprint and curve parameters. An altered key or signature is rejected.
A previous answer cannot satisfy a new nonce. The untrusted relay stores one bounded
mailbox per device for 120 seconds; successful results are not persisted, and a test
cancels on leaving settings or backgrounding. Both users must start the test explicitly.
This is a diagnostic only, NOT a reviewed authenticated key-establishment protocol,
session/channel binding, proof of ongoing liveness, or endpoint access enforcement.
It cannot authorize media. The next stage must use a reviewed authenticated transport
or key-establishment protocol; do not extend this diagnostic into a custom handshake.

Tests: server/test_pairing.py checks relay scoping, pause/revocation and expiry.
android/tests/IdentityProofSelfTest.kt is a standalone JVM test for the signature
verification primitives, replay, role/domain separation and substitution.

## Implemented in Android 0.0.52

Explicit LAN-only mutual TLS 1.3 diagnostic using Android JSSE (Android 10+),
the existing Keystore EC signing identities and exact independently pinned SPKI
fingerprints on both sides. A fresh SSLContext is created per attempt; no weaker
protocol, platform CA fallback, hostname-based trust, or server-supplied pin is
used. The child listens on a specific private Wi-Fi IPv4 address and TCP port
38443 for up to 60 seconds; the parent connects to the manually entered address.
Only a random 32-byte echo is exchanged after mutual certificate authentication.
This test deliberately bypasses the signaling server, not VPN settings. It is
not proof that a future relay or WebRTC media transport is secure. It does not
enforce the server roster or endpoint media authorization and must not be used
to transmit media. Android 8/9 transport support remains to be designed without
a security downgrade. Socket cancellation is bounded by the connect/read
timeouts and accept polling; no background listener is intended.
The API/server remains unchanged.

## Android 0.0.54: Keystore TLS compatibility

Android TLS providers typically sign an already computed digest using opaque EC keys. New keys authorize SHA-256 and NONE, as described in Android KeyGenParameterSpec.Builder.setDigests. Legacy keys remain active until an explicit upgrade creates the v2 alias. No secret export or fallback; local raw ECDSA signing is tested against SHA256withECDSA verification before attempting TLS. A changed own fingerprint invalidates the previous local pin scope; manually verify new fingerprints on both phones. This is diagnostic only. The existing server credentials remain unchanged.

## Required before real media

1. Bind each peer's public key to a trusted out-of-band invitation or independently verified
   fingerprint. Both endpoints must verify the binding; server-reported identity alone
   is insufficient. Existing server-only pairings must not silently become trusted peers.
2. Use a reviewed, standard authenticated key-establishment protocol; authenticate the
   media transport and bind fresh session keys to both verified endpoint identities,
   context, roles and session. Reject substitutions, replay, unknown keys and downgrades.
   Do not design a bespoke encryption protocol.
3. Enforce access permissions and revocation at the child endpoint, not solely on the
   server. Stop affected streams and rotate keys when necessary; no unverified fallback.
4. Only then enable actual audio/video. Direct WebRTC or relays may carry encrypted packets,
   but the server must never receive decryption keys or terminate media encryption.
   Verify by testing a malicious signaling relay and altered/replayed signaling, not only
   successful calls. Keep media keys separate from long-lived signing keys.
5. A browser client must also have a trusted delivery/verification mechanism independent
   of a potentially malicious relay. JavaScript served by that relay alone cannot provide
   this guarantee. Do not ship a browser mode that weakens the threat model.

Do not expose current prototypes to the internet or use them for supervision.
