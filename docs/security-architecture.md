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

## Android 0.0.55 / server 0.0.7: inner TLS relay diagnostic

The same independently pinned Keystore identities authenticate TLS 1.3 through
an untrusted HTTPS byte relay. Android JSSE SSLEngine implements TLS; the relay
has no inner TLS keys. Both endpoints generate independent 32-byte challenges
and echo the peer challenge only after mutual TLS authentication, requiring
their own challenge to return. No application media. Relay labels are untrusted
routing metadata. Server-side credential checks, bounded volatile queues,
fresh attempt nonces and strict sequence numbers constrain routing and resources;
TLS itself authenticates and protects records. No persistent payloads, no weaker
TLS fallback, no automatic trust. Metadata and denial of service remain visible
to the relay. The finite diagnostic has no production stream authorization,
transport efficiency guarantees or reviewed media integration. Android 10+.
The relay is single-worker and is not intended for public deployment.
Negative MITM and record modification tests remain required.

## Android 0.0.57: negative relay diagnostics

Parent-side fault injection exercises the existing TLS implementation, with the
child running the normal test. Wrong-pin mode changes only the expected TLS pin
for this attempt, retaining genuine relay routing labels. A pass requires the
local trust callback to reject a mismatching certificate and the TLS engine to
raise a certificate/TLS exception. Record-corruption mode flips one bit of a
complete encrypted type-23 record after mutual TLS authentication, and requires
an SSLException in that unwrap call. The encrypted record may be application
data or a post-handshake message. No timeout or HTTP failure is accepted as
successful rejection. An ordinary positive test must pass before and after the
negative tests. No saved pin or key changes, no server update. These are targeted
client-side fault simulations, not a full malicious-relay or MITM security audit.
Production endpoint authorization, revocation, replay and media tests remain
required.

## Android 0.0.58: local authorization diagnostic

A child-side permission flag per pinned fingerprint is stored in the existing
credential/own-key scoped local pin store. Legacy and new child pins default
to denied until explicitly allowed. No server response grants local permission.
A normal relay run checks current local state before network calls, certificate
acceptance, application exchange and completion. The direct child TLS test
also checks the policy; the signature diagnostic only lists permitted pins.
Changing a pin list cancels the Compose diagnostic. The explicit local-block
diagnostic permits only a handshake attempt and rejects the matching certificate
in the local trust callback; no application exchange may occur. A pass requires
that callback and a TLS/certificate exception, not a timeout. Test with server
access enabled, then re-enable local access and confirm normal TLS succeeds.
Local and server roster switches remain separate: server IDs are not trusted
cryptographic identities. Production integration must bind management actions
to authenticated endpoint fingerprints, stop active media on revocation, and
test concurrent revocation races. No media or production guarantee yet.

## Android 0.0.59: user-confirmed roster links

A local pin can be associated with one server roster ID by explicit user
selection and confirmation of an independently compared fingerprint. A new
association starts denied. A linked row uses the local pin name and permission,
even when the server omits that row or is unreachable. The roster switch
writes the local decision first, then requests server synchronization;
server replies cannot grant local permission. Linked removal deletes the
pin before contacting the server; revoke-all clears local pins first.
The server-only rows remain labeled as such. Existing unlinked pins retain
their diagnostic permissions. This manual association is not a cryptographic
proof of the server ID and is not the final pairing UX. The separate diagnostic
pin switch can still change local permission without server synchronization.
No media. Production pairing, offline management of all identities, and
concurrent revocation tests remain required.

## Android 0.0.60: finite direct-LAN audio experiment

An explicitly started foreground-only experiment uses the previously tested
mutually pinned TLS 1.3 transport on a separate private Wi-Fi TCP port 38444.
Both roles must agree on the application mode inside authenticated TLS before
capture. The child requires a locally permitted fingerprint linked to a roster
entry, and current microphone permission; the parent checks its local child
pin. Fixed 16 kHz mono PCM, 320 samples/frame, 750 frames maximum. No file
recording, server payloads, background service or plaintext fallback. Local
policy is checked before TLS, capture, each frame and playback. A coroutine
watchdog closes sockets on cancellation, permission loss, Wi-Fi address change
or deadline. Previously delivered audio cannot be revoked. Cancellation and
revocation races, malicious endpoint behavior, negative media-path tests,
latency, reconnect, alarm and production relay integration remain to be tested.
Use only non-sensitive test audio, not real child supervision. Android 10+.
The API/server remains unchanged. This experiment is not a production security
claim and does not complete the gates below.

## Android 0.0.61: explicit audio setup

The audio panel exposes missing roster association or local permission separately.
A user can select an existing unclaimed server row (or the current link) and
explicitly confirm its association with an independently pinned fingerprint and
local permission for the audio experiment. The saved local grant precedes
server synchronization; a server response never supplies or grants a pin.
No change to the audio transport, identity checks, or foreground-only limit.

## Android 0.0.62 / server 0.0.8: finite relay audio experiment

The existing pinned TLS 1.3 context now authenticates a distinct SSLEngine
audio channel over a separate HTTPS mailbox endpoint. The exact application
marker and acknowledgement are encrypted and checked before any capture or
playback. Five seconds of mono PCM are sent in 100 ms batches; all buffers and
requests are bounded. The local permission and microphone permission remain
mandatory and are checked at the transport, capture and playback gates.
Cancellation stops further capture/transmission; a blocking HTTPS request may
take its bounded network timeout to return. Previously delivered audio cannot
be revoked. The relay has no inner keys and stores no audio files. No protocol
fallback, no interoperability with the older identity diagnostic. This is
not general version-downgrade protection for a compromised installation.
No production media security claim, reconnect, alarm, multi-parent streaming,
or background service. Test only with non-sensitive audio. Latency and loss,
active revocation and malicious relay tests remain required.

## Public source and release policy

Public history is intentional. Never commit credentials, private keys,
pairing databases, recording files or secret-bearing logs. Security must
not rely on obscurity. A fixed vulnerability is not made harmless by hiding
its patch; maintain supported versions and independently review fixes.
Production peers must reject unsupported/insecure protocol modes without
fallback. A signed release identifies its published artifact, not a remote
running server. Do not trust release provenance as a substitute for E2EE.

## Android 0.0.63 / server 0.0.9: extended audio and progress watchdog

The foreground-only relay experiment sends 30 seconds of PCM (1500 frames).
Encrypted mode V2 is mandatory at both endpoints before microphone access.
Every five batches (500 ms of audio) the parent returns an encrypted sequential
receipt; the child checks the expected count before proceeding. The parent's
progress clock is refreshed only by authenticated decrypted audio batches, and
the child's by matching receipts. A three-second local monotonic stall deadline
is checked at worker gates and by the foreground UI watchdog. An interruption
stops the experiment; the parent attempts a short alarm tone, subject to device
volume/policy. A blocked HTTPS call can still take its bounded network timeout
to unwind; this is not a hard real-time safety guarantee. The receipt is flow
control, not proof that audio was heard or that its capture time is fresh
against a malicious delaying relay. No background alarm or automatic reconnect.
The relay byte cap is 2 MiB per sender, with the same 64 KiB queue and 120 s
expiry. No Caddy or database changes. Direct audio remains 15 seconds. Test only
with non-sensitive audio and never as the sole means of child supervision.

## Android 0.0.64: bounded audio recovery diagnostic

After an authenticated audio mode has been established, transient transport
failure or stall can trigger a new attempt with a fresh nonce and TLS context.
The former attempt must unwind first; it is not resumed or replayed. A new
session authenticates the same independent pins and checks local permission
and mode V2 again before capture. The parent only clears its outage warning
on actual authenticated audio data, the child on authenticated receipts.
TLS/certificate/security errors and credential refusal are terminal, not
fallback triggers. Up to eight retries, a 90-second recovery window and a
180-second total limit; a blocking HTTPS call may take its timeout to unwind.
A successful restart sends a new 30-second sample. Manual local stop and
foreground lifecycle cancellation stop the local test; the other endpoint
may retry until its limit because a reliable authenticated remote stop has
not yet been implemented. Server 0.0.9 unchanged. No background guarantee,
continuous monitoring, or production alarm. Test only with non-sensitive audio.

## Android 0.0.65: longer audio and authenticated stop

The 60-second foreground audio experiment uses mode V3 only. Each encrypted
batch begins with an application type byte. The child can send a stop type
instead of the next audio batch; the parent can request stop at the next
500 ms receipt boundary. Stop and acknowledgement are authenticated inside
TLS. Successful exchange ends the worker without reconnecting; a local stop
request disables retries. The final acknowledgement may be lost, and a peer
that did not receive it may still alarm/retry. Local stop waits at most four
seconds in the UI for the exchange before cancelling; blocking network I/O
may take its existing timeout to unwind. Capture is checked before each batch;
a bounded amount of already captured/in-flight audio may still be delivered.
Local revocation and lifecycle cancellation remain fail-closed and do not
depend on graceful stop. A fresh TLS session is mandatory on recovery.
The 2 MiB sender cap is unchanged (60 seconds of PCM = 1,920,000 bytes before
TLS/framing overhead), the initial join limit is 40 seconds and per-attempt
deadline is at most 115 seconds within the 120-second relay lifetime.
Total experiment limit is 240 seconds. No server update, background
monitoring or production safety guarantee. Test only with non-sensitive audio.

## Android 0.0.66 / server 0.0.10: continuous foreground audio

Mode V4 runs on a separate stream endpoint. Healthy audio has no application
duration or cumulative byte cap. Audio capture/playback loops are cancellable
and retain bounded buffers. Receipt and relay sequence counters are 64-bit.
Mutual TLS and independently pinned identities, local grants, progress checks
and authenticated stop remain mandatory. The relay has 16 attempt slots,
64 KiB per-recipient queues, renewable 20-second idle leases, and per-attempt
exchange rate/burst bounds. Old diagnostic endpoints keep their original limits.
The server never processes plaintext audio. Recovery after an authenticated
connection retries transient failures with bounded backoff until stopped or
a terminal policy/security/protocol error. Fresh contexts and nonces on every
attempt. An alarm tone repeats while the parent warning is active; OS policy
may suppress it. First connection still has a 40-second deadline. An undelivered
stop can leave the other phone retrying until the operator stops it. No durable
remote-stop guarantee, independent capture-freshness guarantee, background
monitoring, real-time guarantees or public deployment. Long-duration resource,
TLS lifecycle and active revocation tests remain required.

## Android 0.0.67: explicit background audio service

The continuous V4 stream is owned by a non-exported Android foreground service,
not a Compose lifecycle effect. Explicit visible user action and notification
permission/channels are required; child microphone permission is checked before
start and at transport gates. Role-specific foreground service types and a
service-scoped partial wake lock support screen-off operation. The service
uses the existing independent pin and live local grant checks, fresh TLS on
recovery, authenticated stop, and progress watchdog. No pairing secrets in
intents or notifications. No sticky restart, boot start or silent capture.
Identity upgrades are refused while the service is active. The parent repeats
outage tones during recovery and posts a terminal failure notification.
OS policy, Doze, force-stop, process death, audio focus and device restrictions
can still interrupt operation; no guaranteed alarm after process death. Direct
LAN diagnostic remains foreground-only. Test both roles with screen locked,
other apps visible, and relay outages; no server changes. Noise detection,
muted listening, notification-only mode, and a trusted web client with
privacy-preserving push notifications are future work. Do not rely on this
prototype for child supervision.

## Android 0.0.68: parent-local sound alerts

Alert-only mode silences the parent AudioTrack and writes zero samples while
continuing authenticated V4 audio exchange and independent outage monitoring.
The parent calculates RMS dBFS over each decrypted 100 ms PCM batch, with
a configurable local threshold, five-batch onset, 4 dB hysteresis, ten-batch
quiet rearm and 15-second minimum alert spacing. No acoustic calibration or
cry classification. Only a generic local Android notification is emitted; the
relay receives no additional audio metadata or decryption keys. A separate
notification channel allows user-controlled sound. System policy, permission
changes, process death and network delay can suppress or delay alerts. No
protocol, server or Caddy change. No browser alerting or production guarantee.
Audio jitter and transport efficiency remain separate work.

## Android 0.0.69: sound-triggered listening

The previous notification-only mode now also opens local playback after five
consecutive loud batches, with a ten-second hold after the last batch above
the episode hysteresis threshold. Playback is independent of notification
cooldown and starts on the triggering batch; earlier muted samples are not
retained or replayed. A new connection or sensitivity change clears the gate.
Continuous listening remains available by disabling the option. Both the
detector and playback callback run on the same worker. No server or protocol
change, no additional metadata, and no new recording. Android audio routing,
volume, DND and scheduling can still affect audibility; not a safety guarantee.

## Android 0.0.70: finite direct camera experiment

A separate private-LAN mutual TLS 1.3 socket and exact camera mode marker
allow five rear-camera JPEG frames only after independent pin verification
and current local media permission. Camera2 uses a supported bounded JPEG
size; the receiver validates byte length, MIME and decoded dimensions before
display. Per-frame authenticated acknowledgements, explicit camera permission,
foreground lifecycle and a socket/resource watchdog constrain the experiment.
No camera access on the parent, no audio, no server relay or application disk
recording. Displayed image memory is not a secure-erasure guarantee and OS
screenshots/recents or camera HAL buffers are outside this experiment.
No background video, continuous media, adaptive encoding or production claim.
Audio service must be stopped before the camera experiment. Camera capture,
cancellation, local revocation and malformed-frame handling require practical
device testing. Test non-sensitive scenes only.

## Android 0.0.71: camera compatibility and diagnostics

The foreground state is published on the main thread to an atomic flag.
The camera test searches rear IDs for a supported bounded JPEG configuration;
receiver and sender retain a 2 MiB frame cap, 1920-pixel side cap and 2,073,600
pixel area cap. Bounded local diagnostic stages and Camera2 numeric error
codes distinguish network, TLS, mode, selection, setup, capture and frame
failures without logging secrets or images. Longer setup and total timeouts
remain finite. No relaxation of authentication, local permissions or foreground
operation; audio and server unchanged. Device testing still required.

## Android 0.0.72 / server 0.0.11: finite camera relay

A separate relay namespace and exact encrypted camera mode marker isolate this foreground five-frame test from audio and older diagnostics. The existing JSSE engine driver is reused without modifying audio behavior. Capture starts after mutual independent pin verification and mode agreement. The sender checks local media authorization and camera permission, and the receiver validates JPEG length, MIME and dimensions before displaying. Each 4 KiB chunk is acknowledged inside TLS, then the decoded frame is acknowledged. The mailbox has 16 attempt slots, 64 KiB recipient queues, 12 MiB per sender, 16,000 exchange requests and a fixed 120-second expiry. Client deadlines and cancellation remain bounded; camera resources close on local denial, lifecycle exit or deadline. A blocking HTTPS request may take its network timeout to unwind. No app disk recording or server media keys, no continuous video or simultaneous audio, and no background camera. This is not a production security or latency guarantee.

## Android 0.0.73: finite live JPEG preview

A user-selected preview mode over the existing camera mailbox uses a distinct
mutually authenticated encrypted mode marker and acknowledgement. There is no
mode downgrade. The sender and receiver enforce at most 40 frames and 256 KiB
per frame (10 MiB raw maximum before TLS and framing within the 12 MiB mailbox
cap), existing JPEG dimension limits, and bounded timeouts. Per-chunk TLS
inputs remain 4 KiB; the preview acknowledges every 16 KiB window and each
decoded frame. The original five-frame modes are unchanged. Lower JPEG quality
and a shorter pause are an experiment, not guaranteed smooth video. The parent
reports average received FPS after the first frame and labels a completed
sample as the last image, not live. Local grants and camera permission are
still required. No server change, audio coexistence, automatic camera recovery,
background video, capture freshness proof or production monitoring. A separate
efficient media transport and further security testing are required.

## Android 0.0.74: preview transport measurement

Preview V2 retains the exact pinned mutual TLS 1.3 authentication, local
permissions, bounded JPEG and relay quotas, and foreground cancellation.
The outer HTTPS factory is reused only within the selected server/CA scope,
without changing platform hostname verification, redirects or trust roots.
The platform may reuse sockets; this is not a guaranteed persistent stream.
Only the preview uses larger 16 KiB TLS application inputs, 32 KiB receipt
windows and shorter empty-poll delays; the existing audio defaults are
unchanged. Both phones must select V2; no downgrade. The receiver reports
arrival FPS and each side reports live HTTPS call count and average duration,
not capture freshness or end-to-end latency. Lower JPEG size/quality and
shorter pause are experimental. The existing server cap and deadline remain.
No new server endpoint or library. No claim of production performance,
continuous video or security audit.

## Android 0.0.75 / server 0.0.12: binary WSS preview transport

A separate native-client WebSocket endpoint forwards bounded binary inner TLS records without per-record polling, Base64, or media parsing. WSS authenticates the server only; peer authentication remains independent mutual pinned TLS 1.3 and exact encrypted preview V3 mode agreement before capture. Server routing headers and roster authorization cannot substitute for endpoint pins. The server rechecks roster authorization about once per second, bounds connection slots, message size, queues, deadlines and per-direction totals. Local media authorization and foreground cancellation remain checked at engine/camera gates. The client bounds its application receive/send queues and closes on overflow. A malicious server can still delay, drop, or send oversized WebSocket messages; library parsing and availability require further adversarial testing. No background camera, audio coexistence or video codec. Five-frame and audio transports unchanged. New pinned library dependencies require compatibility and security review before release.

## Android 0.0.77: repeating camera source

Only the finite WSS preview uses repeating YUV capture and local JPEG encoding.
A conflated availability signal and acquireLatestImage avoid an application
backlog; image ownership remains local and images are closed before sending.
Even full-frame dimensions and stride bounds are checked, with a 307200-pixel
cap and existing JPEG byte cap. No camera access before mutual TLS and local
authorization. Existing encrypted frame format, server limits, cancellation,
five-frame modes and audio are unchanged. Sender timing is local processing
and round-trip transfer time, not proof of freshness or a guaranteed frame rate.
No continuous or background video yet. Device tests required.

## Android 0.0.78: bounded preview pipeline and compact framing

Preview V4 retains mutual TLS 1.3, local grants and all finite server limits.
A separate camera encoder feeds one replaceable pending JPEG; the TLS worker
alone owns transport and sequence numbering. Discarded buffers are wiped on
replacement/cancellation, and camera images remain locally owned. The encrypted
8-byte header is packed with the first payload; intermediate 32 KiB windows
are acknowledged and the final decoded-frame receipt replaces a redundant
last-window receipt. No fallback to V3. Both peers must update. Five-frame
modes, audio and server unchanged. Screen-off camera, continuous video, codec
optimization, adversarial and device tests remain future work.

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
