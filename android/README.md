# Open Baby Monitor — Android 0.0.1

**English** | [Čeština](README.cs.md)

UI prototype only. No live monitoring, networking, camera or microphone access is implemented. Do not rely on it as a baby monitor.

## Build

JDK 17, Android SDK 36, Build Tools 36.0.0, Gradle 8.13. Set ANDROID_HOME to your SDK. Run `gradle :app:assembleDebug` from this directory. The APK is at `app/build/outputs/apk/debug/app-debug.apk`.

Generate the Gradle wrapper using the trusted Gradle 8.13 installation:

```
gradle wrapper --gradle-version 8.13 --distribution-type bin --gradle-distribution-sha256-sum 20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78
```

## Project roadmap

- Android 8+ (API 26), Czech and English, native Kotlin + Compose.
- Self-hosted server for local and internet connections; browser parent unit for iOS and desktop.
- Separate, named viewer invitations with unique one-time credentials, atomic redemption, persistent revocable sessions, expiry and permissions. Store only credential hashes; authenticate and authorize all media connections; no password in URLs or logs.
- Encrypted transport, loss-of-connection alarms, battery status, no media recordings, tests on real devices.
- F-Droid, optional BTC / Lightning donation links, no required cloud or subscription.

None of these monitoring features is implemented in this prototype.
