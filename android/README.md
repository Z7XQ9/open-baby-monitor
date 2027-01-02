# Open Baby Monitor — Android 0.0.77

**English** | [Čeština](README.cs.md)

UI and HTTPS health-test prototype. Code-based server pairing is implemented; no live monitoring, peer authentication, camera or microphone access is implemented. Do not rely on it as a baby monitor.

## UI 0.0.77

Select system language, Czech or English in App settings. The home screen is the center of a three-page horizontal pager, with the parent unit to its left and the baby unit to its right. Role buttons animate to the corresponding page. The three titles move and grow with the swipe and can also be tapped. A single gear stays fixed at the bottom right across all three pages; the other four controls slide into view beside it on role pages. The gear opens monitoring (on role pages), language and server settings. Swipe slightly inside the display to avoid Android's system Back gesture. Media controls are disabled and planned options are clearly marked. Icons are temporary vector assets. Device testing pending.

The home and baby-unit pages share a bottom start/stop button: red when off or faulty, green with a pulsing indicator when the demo is active. The action text and explicit no-live-monitoring demo label are inside the button. Stopping requires a centered Yes/No confirmation. App settings has a nonpersistent fault simulation selector for network, server, TLS, camera and microphone permission, and connection loss. Clicking the red fault button expands its details upward. Simulated faults stop the demo; clearing a fault does not restart it. No actual automatic fault detection or camera/microphone permissions are implemented yet.

The baby unit has UI-only camera-switch (Yes/No confirmation) and flashlight controls in the toolbar above its preview. Device-declared features gate the controls, but do not prove hardware works. The flashlight demo is available with a selected rear camera and declared flash, independently of demo monitoring state; switching cameras, stopping or simulated faults reset it. No actual camera or torch is activated.

The default device network is observed via Android. A red crossed dish indicates no network; a neutral dish indicates a network without confirmed live monitoring. The dialog has two buttons for full Android Wi-Fi and network settings, rather than the transient Internet panel, and warns about metered connections. Mobile data selection checks all active logical SIM slots on demand, without requesting phone-state permission; all absent slots show a SIM/eSIM notice, unsupported hardware shows a Wi-Fi-only notice, and unknown states allow opening settings. The baby-unit preview is followed by explicitly labeled example parent units with status dialogs and local demo access switches. No actual pairing or authorization is implemented.

The local battery placeholder is hidden in the baby unit; the remote battery placeholder remains in the parent unit. The demo start/stop button states its current status before the action.

Camera switch confirmation can be disabled only after confirming a switch with Do not show again, and re-enabled in Display and controls. The sound level meter can be placed outside the video (default) or in a translucent rounded overlay at its bottom. Both preferences are stored locally; the meter remains a no-signal placeholder.

The baby unit displays up to four visible sample viewers with internal scrolling. Settings can add, reorder and delete samples; their order and switches persist locally. The sound test simulates a green-to-amber-to-red signal. Without a configured HTTPS server, the start control expands a warning and link to settings. Direct serverless local mode, QR invitations, one-time verification codes and real authorization remain planned.

Viewer management uses separate outlined cards with order controls, invitation type and recorded addition date (older samples have unknown dates). The baby-unit audio demo now displays 19 independent frequency-band shapes with bass, midrange and treble test sliders; real FFT analysis is not implemented.

Sample viewers can be renamed by tapping their names; names and total count are retained. The frequency meter is always inside the preview. The child-only landscape layout uses a left camera and height-constrained, scrollable viewer list on the right, with icon-only network control and bottom home/settings controls. Orientation changes keep the activity alive; Android provides its rotation transition. Other screens retain their previous layout.

Landscape child layout places a wider, adaptive preview frame at the left safe-area edge, with child title above and clickable home title below, both centered on the preview. Network, camera switch and flashlight controls form a translucent vertical overlay on the left of the preview; the sound meter is also translucent. The preview takes about 61–66% of the central width, and future video will fit without stretching. The child page accepts only a downward return gesture, independently of the portrait pager. The viewer list is aligned to the preview and the mode control sits beneath the list only. The vertical dock stays on the right. Landscape paging is vertical: swipe down from the child page to home. Portrait paging remains horizontal. Rotation uses Android's native transition.

The child unit no longer displays the local-network satellite above or inside the preview. Viewer satellite icons and the parent unit are unchanged. Network issues appear in the red mode control with a link to Android connectivity settings. Starting the demo on mobile data or potentially metered connections requires acknowledgment unless the user opts out; the warning can be restored in app settings. The check uses Android network capabilities, not a server health check. No real media transmission is performed.

In portrait child mode, the camera switch and flashlight controls now overlay the upper-right corner of the preview on a translucent background. The separate toolbar row is removed and the preview starts closer to the title. Landscape and parent layouts are unchanged.

The child unit offers a full-screen preview from the upper-left corner in either orientation. The app hides system bars temporarily, keeps the camera controls and spectrum in translucent overlays, collapses the viewer list by default (centered when expanded), and uses the same translucent mode control with existing checks and dialogs. Exit via the upper-left icon or Back; the ordinary view and demo state are preserved. This is a UI prototype, not a live camera preview.

In fullscreen, warning details and the centered viewer panel grow with their content up to the available display height; scrolling is needed only if the content cannot fit. Opening either panel closes the other. The viewer count and mode action remain outside the scrollable content. Normal preview layouts retain their previous limits.

The middle page has revised role descriptions. In landscape the baby monitor and parent unit appear side by side, with a child navigation title above and parent navigation title below. The monitoring mode button and settings remain available. The child and parent screens are unchanged.

Landscape home role gestures use explicit finger direction: up opens the baby monitor, down opens the parent unit. The default pager gesture is disabled on home and child to avoid conflicts; the child title now matches the role label.

Landscape home now uses a single direction recognizer on the entire page, reading finger displacement before nested scrolling. Native vertical pager touch scrolling is disabled on all landscape pages; portrait paging is unchanged. Up from home opens the baby monitor, down opens the parent unit; down from baby returns home. Parent return remains available via upward gesture outside consumed scrolling or the exit button.

The parent unit has its own full-screen view, remote baby-monitor battery percentage, satellite and four signal bars, and a connection-details dialog. No local phone readings are substituted for remote data. The default is unknown; explicitly labeled Wi-Fi and mobile-data UI examples can be selected in the dialog and are not persisted. Live telemetry and media are not implemented. Child and home layouts and gestures remain unchanged.

The parent signal has a descriptive label and is left-aligned with the preview. In portrait, the preview fills remaining vertical space instead of enforcing a 4:3 frame, while the status, prototype notice, and exit controls remain visible. Landscape preview sizing is unchanged.

The parent signal uses bars without the satellite and a rectangular clickable area to prevent clipped text. Both parent preview modes offer a remote flashlight UI example. Choose a sample connection and front camera in connection details to test the confirmation, including the optional persistent skip preference. No actual flashlight command is sent; without sample data the button opens the details. Real remote capability checks and control remain unimplemented.

The parent status shows the configured server's verified HTTPS health-check availability (not a live session), refreshed every 30 seconds after each check while the parent screen is composed and selected. Tap Server to open existing HTTPS settings and change the address. Remote power-supply status is unknown by default and simulated only in the explicitly labeled examples. Local network server discovery and live telemetry are not implemented yet.

The parent landscape page uses a wide, height-adaptive camera frame across the safe display width. The exit-monitoring button, spectrum and bottom controls are overlaid inside the frame; exit returns to the middle page. Landscape fullscreen also has an exit-monitoring action. Portrait and child/home layouts are unchanged. No live video or monitoring is implemented yet.

Parent landscape now places the vertical control rail on the left and overlays signal, server, battery, flashlight, exit and audio indicators within the preview. Only a compact role header remains outside the normal landscape frame. The duplicate server-address footer is omitted in landscape; server settings remain accessible through the server indicator. The prototype warning remains visible as an overlay. Immersive landscape shares this layout; portrait and other pages are unchanged.

In both parent landscape modes, the control rail is on the right. The left in-picture rail groups fullscreen, remote flashlight, signal, server, battery percentage and power-supply status. Signal and battery open the details dialog; server opens server settings. The center remains clear apart from the existing bottom exit, audio and prototype warning overlays. Portrait and other pages are unchanged.

Parent landscape uses an 84 dp information rail with signal bars only, an outlined battery icon with percentage, and stacked server and power labels. The title is overlaid on the image, so the frame fills the available page; immersive landscape places safe insets on controls rather than on the image. System bars remain in normal mode. Portrait and other screens are unchanged.

In the parent portrait fullscreen view only, the remote flashlight button moves to the bottom dock, between the alert icon and settings. The fullscreen toggle remains in the upper-left corner and the status area can use the space formerly occupied by the flashlight. The existing remote flashlight demo state and warning are unchanged. Other layouts are unchanged.

Server settings automatically perform a bounded local DNS-SD scan while foregrounded. Select a discovered IPv4 HTTPS address, then use the existing save, certificate verification and health check. Discovery never changes trust or sends requests automatically. The server must advertise _obm._tcp via Avahi (see server README). QR provisioning and pairing are not implemented yet.

Initial pairing is available in global settings with server 0.0.2. Enroll the child with a server-issued code, create a one-time parent invitation, redeem it on the parent and verify each credential. Tokens are stored in private app preferences bound to the server address and trust configuration. Changing either clears local credentials. QR, individual revocation and media are not implemented yet.

The child screen now displays the actual authorized parent roster from server 0.0.3, refreshing every five seconds while visible. The Add parent unit button creates a one-time invitation and opens the Android share chooser. Existing enrollment and redemption remain in settings. Roster entries are not proof of live connectivity. No QR or media yet.

Parent roster switches now pause/resume individual server credentials without re-pairing (server 0.0.4). The gray signal icon means live status is unknown; red crossed means paused. No media yet.

With server 0.0.5 the real parent roster also appears in global settings for an enrolled child. Tap a name to rename, use the switch to pause, or remove a parent permanently. A parent can sign out in device pairing settings; this revokes its own credential on the server, including when paused. Existing pairings remain valid. Live presence and media remain unimplemented.

Android 0.0.77 generates a stable per-installation P-256 signing identity in Android Keystore. Global settings display its public SHA-256 fingerprint, local signature self-test and available hardware-protection status. No server changes, network registration or peer authentication yet. See [security architecture](../docs/security-architecture.md).

Android 0.0.77 adds local expected peer fingerprints in global settings for existing paired devices. Compare the entire SHA-256 fingerprint directly on the other phone, assign a local name and confirm. One child may pin multiple parents, one parent may pin one child. Pins are scoped to the current credential and local key, cleared on pairing reset; no server lookup, signature exchange or media authorization uses these pins yet. Removing a local pin does not revoke a server credential. Do not treat this as completed peer authentication.

Android 0.0.77 adds an explicit two-phone signature diagnostic with server 0.0.6. Both users start the test from expected peer identity settings. Fresh random challenges, role and both pinned fingerprints are bound into ECDSA signatures. Results are not persisted or used for media; no key agreement yet. See [security architecture](../docs/security-architecture.md).

Android 0.0.77 adds an explicit direct-LAN mutual TLS 1.3 diagnostic (Android 10+). Start on the child, enter its displayed private IPv4 address on the parent, and start the test. Both certificate SPKI fingerprints must match independently stored pins; only 32 random bytes are echoed. No server update, no weaker TLS fallback, and no camera/microphone. This is not a production media channel or access enforcement. VPN or Wi-Fi isolation may prevent the test.

Android 0.0.77 clarifies the direct TLS diagnostic role, missing credential or pin, and distinct connection/handshake/echo errors. The test still requires mutual pinned TLS 1.3 without fallback. No server update.

Android 0.0.77 tests raw ECDSA signing of a precomputed SHA-256 digest required by Android TLS providers. Existing SHA-256-only Keystore keys can be explicitly upgraded to a new alias authorizing SHA-256 and NONE; the public fingerprint changes, so both phones must pin the new fingerprints again. Server pairing is unaffected. No silent rotation or weaker TLS fallback. TLS errors show bounded exception chains and local certificate reason codes.

Android 0.0.77 adds a finite mutually pinned TLS 1.3 relay diagnostic through server 0.0.7. Start on both phones within 90 seconds. No peer IP address required. Android JSSE SSLEngine handles inner TLS; no media or endpoint stream authorization is implemented. No new dependencies.

Android 0.0.77 adds parent-side negative relay diagnostics. Start the regular relay test on the child, then select wrong expected fingerprint or altered encrypted record on the parent. Wrong-pin testing preserves real routing labels; ciphertext testing flips a byte of a complete encrypted record after authentication. Success requires local TLS rejection at the relevant check; timeouts or unrelated errors are not passes. Repeat the normal relay test after both negative diagnostics. No saved pins or server changes.

Android 0.0.77 adds a child-local permission flag per independently pinned fingerprint, separate from server roster access. Legacy pins and new pins default to blocked on the child until explicitly enabled. The relay checks live local policy before requests, during TLS certificate validation and before diagnostic application exchange/completion; the direct child TLS test also checks it. Blocked-peer negative test: leave server access enabled, switch local permission off, start local rejection test on the child and ordinary relay test on the parent. Only the child's certificate-policy rejection counts as success. Then enable local permission and repeat the normal relay test. Existing identities and pairings remain unchanged. No server update. Still diagnostic, not production media authorization.

Android 0.0.77 lets the child operator manually link a server roster entry to an independently pinned local fingerprint using its satellite details. Linking starts blocked; the linked roster switch changes the local permission first and then requests a server update. Linked rows remain visible offline, with local names and permission. Unlinked rows are labeled server-only. Removing a linked row deletes its pin locally first; revoke-all clears local pins before contacting the server. No automatic server ID trust. Existing unlinked pins retain diagnostic permissions; production pairing and media are still pending. No server update.

Android 0.0.77 adds an explicit foreground-only 15-second mono PCM audio experiment over a direct private Wi-Fi mutually authenticated TLS 1.3 connection (TCP 38444, Android 10+). The child requires a linked, locally allowed fingerprint and microphone permission; the parent requires its pinned child. Start on the child first, enter its Wi-Fi IP on the parent. Both screens must remain open. No server update, disk recording, camera, background monitoring, or plaintext fallback. A watchdog closes sockets on cancellation, permission loss, or local revocation; this is not yet a production monitor. Test only with non-sensitive audio.

Android 0.0.77 exposes the reason each pinned child-side audio peer is not ready and offers explicit roster association and local permission directly in the audio test panel. The operator selects an existing server row and confirms the independently pinned fingerprint; the local grant is written first, then server synchronization is requested. No automatic association or relaxation of TLS or local permission checks. No server update.

Android 0.0.77 and server 0.0.8 add a five-second foreground audio experiment through the server. Use the new audio-through-server button on both phones. No peer IP required; separate relay namespace and exact encrypted application version agreement. Local fingerprint permission and mutual TLS 1.3 are mandatory. The relay sees opaque TLS records only, stores no audio files, and uses bounded queues. Direct audio remains available. No production monitoring, background service or latency guarantee.

Android 0.0.77 extends the relay audio test to 30 seconds with encrypted protocol V2 and an authenticated batch receipt every 500 ms of audio. The parent watches actual decrypted batches; the child watches authenticated receipts. Three seconds without progress aborts the test, with a persistent foreground warning and a best-effort parent alarm tone. No automatic reconnect; intentional local stop does not alarm locally. Server 0.0.9 raises the bounded per-sender limit to 2 MiB; existing Caddy routes remain unchanged. Both phones must update. The 15-second direct test is unchanged. Not for real supervision.

Android 0.0.77 adds bounded automatic relay audio recovery after an authenticated connection is interrupted. A fresh nonce, TLS context and peer authentication are required for every attempt. The foreground warning remains until actual decrypted audio/receipts resume; no TLS or authorization-error fallback. Up to eight retries, a 90-second recovery window, and a 180-second total experiment limit, subject to bounded network call unwind. A recovered session starts a fresh 30-second audio test, not a replay of buffered microphone data. Manual local stop, leaving the screen and loss of local permission stop recovery. Server 0.0.9 and Caddy are unchanged. Not production monitoring.

Android 0.0.77 extends the foreground relay audio experiment to 60 seconds. Both phones must update: encrypted application protocol V3 adds a typed audio batch and authenticated stop/ack control. Either phone can request stop during healthy playback; the peer finishes without reconnecting when the stop exchange succeeds. The sender of a final acknowledgement cannot prove it arrived; local termination after a failed or timed-out exchange is labeled unconfirmed. Stop during outage remains local and the peer may warn/retry. Recovery remains bounded (8 retries, 90 seconds per recovery, 240 seconds total). Server 0.0.9 and Caddy unchanged, existing 2 MiB and 120 s server limits respected. Direct audio unchanged. No background monitoring.

Android 0.0.77 / server 0.0.12 replace the one-minute relay audio sample with foreground continuous mode V4, on a separate endpoint. No cumulative byte or duration cap during a healthy stream. Transport recovery after authenticated mode retries with bounded backoff until explicitly stopped, local permission is lost or a terminal security/protocol error occurs. Parent warning tones repeat while an interruption remains. Mutual TLS, local grants and authenticated stop remain mandatory. The initial connection still has a 40-second deadline. Direct LAN test unchanged. Both phones and server must update. No background service, video, production monitoring or availability guarantee.

Android 0.0.77 moves the continuous server audio worker, progress watchdog and recovery tones into a user-started non-exported foreground service (microphone on child, mediaPlayback on parent). Enable notification permission and both channels before starting. Start from visible settings, then lock the phone or switch apps. Persistent notification and settings status offer stop. A partial wake lock is held only during the service; no automatic restart or boot start. Terminal parent failure posts a separate warning. The direct LAN test remains foreground-only. Server 0.0.12 unchanged. Screen-off, Doze, OEM restrictions and process-death behavior require testing. Noise-only mode and web notifications remain future work.

Android 0.0.77 adds parent alert-only mode in global settings, with a local adjustable RMS threshold (-55 to -15 dBFS, default -35). The parent continues receiving and authenticating audio while muting playback. Five consecutive 100 ms batches above threshold trigger a separate noise notification; one second below threshold minus 4 dB rearms detection, with a 15-second cooldown. Connection alarms are independent. No server or wire protocol change, no audio storage or classifier. System notification settings can suppress alerts. Test using non-sensitive sounds, including screen-off and outages. Not for child supervision.

Android 0.0.77 changes sound-triggered listening to open playback automatically on five loud batches, keeping it audible for 10 seconds after the last above-hysteresis batch. Notification cooldown does not block listening. Switch off the option for continuous playback. Reset the gate on reconnect or sensitivity change. No server, wire format or TLS changes. The first 400 ms of the triggering event may be muted; no pre-roll buffer. A standalone detector test can be run from the android directory with `kotlinc app/src/main/java/io/github/z7xq9/openbabymonitor/NoiseDetector.kt tests/NoiseDetectorTest.kt -include-runtime -d noise-test.jar` followed by `java -jar noise-test.jar` (do not commit the generated jar).

Android 0.0.77 adds a separate foreground direct-LAN camera experiment (Android 10+, TCP 38448). Stop the audio service, allow camera on the child, start the image test on the child and enter its displayed IPv4 address on the parent. Five bounded JPEG frames from the rear camera are captured only after mutually pinned TLS 1.3 and mode agreement; each is acknowledged and displayed on the parent. No disk recording, server relay, audio, continuous video or background camera. Local media authorization remains mandatory. Leaving settings or changing permission cancels the trial. Use non-sensitive test scenes. Camera behavior and cleanup require device tests. No server update.

Android 0.0.77 adds per-stage camera failure diagnostics and Camera2 error codes. The foreground lifecycle gate is published atomically from the main thread. The camera test selects the first rear camera with a supported bounded JPEG configuration and accepts up to 1920x1080 pixels (2,073,600 total) and 2 MiB per frame. TLS pins, permissions and the five-frame limit are unchanged. No server update. If the test fails, report diagnostic codes from both phones.

Android 0.0.77 / server 0.0.12 add a separate five-frame camera relay diagnostic. Start the server image button on both phones within 45 seconds, after stopping audio. No peer IP required. Existing camera selection and bounded JPEG validation are reused; a fresh mutually pinned TLS 1.3 session and encrypted camera mode agreement precede capture. Authenticated 4 KiB chunk receipts bound outstanding data. No application recording, continuous video or background camera. Direct camera and audio behavior remain unchanged. Device tests required.

Android 0.0.77 adds a separate experimental live JPEG preview button for up to 40 frames over the existing camera relay. Both phones must choose the same mode; the encrypted preview marker differs from the five-frame mode, with no fallback. The receiver displays measured average arrival FPS, not an advertised camera frame rate. Capture uses the tested rear-camera selection, JPEG quality 55, 256 KiB/frame maximum and a 100 ms inter-capture pause. The client sends 4 KiB pieces with authenticated receipts per 16 KiB window and completed frame. The old 12 MiB and 120-second mailbox bounds remain; high-detail images exceeding the limit abort. No server update, continuous video, audio coexistence or background camera. Test non-sensitive scenes only.

Android 0.0.77 tests JPEG preview V2 with a session-scoped outer HTTPS trust context (allows platform connection reuse), 16 KiB application chunks, authenticated receipts after 32 KiB or end of frame, 10 ms empty poll delay, JPEG quality 50, target 320x240 supported size and 25 ms pause. The parent still displays average arrival FPS, and both endpoints display cumulative live HTTPS request count and average call time (excluding initial join/handshake). No server change, new dependency or change to audio driver defaults. The old five-frame modes remain unchanged. Actual improvement must be measured; this remains a finite JPEG test, not a production media transport.

Android 0.0.77 / server 0.0.12 replace the 40-frame preview polling transport with a persistent binary WSS relay (preview V3). Outer server CA and hostname verification, no redirects; inner mutually pinned TLS 1.3 and local authorization remain mandatory. No Base64 or per-record HTTP request. The five-frame tests and audio remain unchanged. Requires pinned OkHttp 4.12.0 and server websockets 16.0; dependency audit/update required before release. Both phones and server must update. FPS is measured at the receiver; no performance guarantee, video codec or public deployment.

Android 0.0.77 includes the numeric HTTP status in camera failure diagnostics. WAIT_PEER with HTTP_404 suggests a missing proxy route or old backend; HTTP_403 suggests a rejected WebSocket handshake; HTTP_502 suggests a proxy/backend connection problem. The code alone does not establish the root cause. Server and media authentication are unchanged.

Android 0.0.77 changes only the 40-frame WSS preview camera source to a repeating Camera2 YUV stream. The worker takes the latest available frame, converts stride-aware YUV to NV21, encodes JPEG locally, and sends via unchanged authenticated TLS framing. Supported even full-frame sizes up to 307200 pixels, target 320x240. No application frame backlog, new library or server change. Child displays average acquire/encode and send/receipt times; parent displays arrival FPS. Still finite, foreground only, no audio coexistence or production monitoring. Device compatibility and performance require testing.

## Build

JDK 17, Android SDK 36, Build Tools 36.0.0, Gradle 8.13. Set ANDROID_HOME to your SDK. Run `gradle :app:assembleDebug` from this directory. The APK is at `app/build/outputs/apk/debug/app-debug.apk`.

Generate the Gradle wrapper using the trusted Gradle 8.13 installation:

```
gradle wrapper --gradle-version 8.13 --distribution-type bin --gradle-distribution-sha256-sum 20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78
```

## Test HTTPS (development, device testing pending)

Save the HTTPS server origin (no path) in Server settings. For a public CA, no import is needed. For a private Caddy CA, obtain the public root certificate and its SHA-256 certificate fingerprint independently from your server. For example, on the development server:

```bash
sudo openssl x509 -in /var/lib/caddy/.local/share/caddy/pki/authorities/local/root.crt -noout -fingerprint -sha256
```

Copy only the public root.crt to the phone. Enter the fingerprint (hex, colons optional) in the app, import the certificate using the file picker, and select Test connection. This is the certificate DER fingerprint, not a hash of the PEM file. Trust is restricted to the saved server address and removed on address change. Hostname checks remain enabled; redirects are rejected. No system CA installation is required. A successful health test is not a monitoring session.

## Project roadmap

- Android 8+ (API 26), Czech and English, native Kotlin + Compose.
- Self-hosted server for local and internet connections; browser parent unit for iOS and desktop.
- Separate, named viewer invitations with unique one-time credentials, atomic redemption, persistent revocable sessions, expiry and permissions. Store only credential hashes; authenticate and authorize all media connections; no password in URLs or logs.
- Encrypted transport, loss-of-connection alarms, battery status, no media recordings, tests on real devices.
- F-Droid, optional BTC / Lightning donation links, no required cloud or subscription.

None of these monitoring features is implemented in this prototype.
