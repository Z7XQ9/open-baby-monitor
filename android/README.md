# Open Baby Monitor — Android 0.0.7

**English** | [Čeština](README.cs.md)

UI and HTTPS health-test prototype. No live monitoring, pairing, camera or microphone access is implemented. Do not rely on it as a baby monitor.

## UI 0.0.7

Select system language, Czech or English in App settings. The home screen is the center of a three-page horizontal pager, with the parent unit to its left and the baby unit to its right. Role buttons animate to the corresponding page. The three titles move and grow with the swipe and can also be tapped. A single gear stays fixed at the bottom right across all three pages; the other four controls slide into view beside it on role pages. The gear opens monitoring (on role pages), language and server settings. Swipe slightly inside the display to avoid Android's system Back gesture. Media controls are disabled and planned options are clearly marked. Icons are temporary vector assets. Device testing pending.

The home and baby-unit pages share a bottom start/stop button with a pulsing green indicator. This is explicitly labeled a UI-only demo, without camera, microphone or transmission. The demo state survives page swipes but resets on activity recreation. The indicator sits inside the right edge of the button, with a smaller explanatory caption below the main text. Stopping requires explicit confirmation in a centered dialog (Yes on the left, No on the right); dismissing leaves the state unchanged.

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
