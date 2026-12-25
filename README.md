# Open Baby Monitor

Open-source, self-hosted baby monitor project. One Android application is intended to provide both the child and parent units; a web viewer is planned for iPhone, iPad and desktop.

**Development prototype 0.0.1 — not a working baby monitor.** Do not use it to supervise a child. There is no live audio/video, pairing, connection alarm or Android-to-server communication yet.

[English](#start-here) · [Česky](#kde-začít)

## Start here

| Component | Where it runs | Instructions |
| --- | --- | --- |
| Android app | Android 8+ phones (API 26+) | [Android source and APK build instructions](android/README.md) |
| Server | Raspberry Pi / compatible Linux host | [Server installation and diagnostics](server/README.md) |
| Browser viewer | iOS and desktop browsers | Planned, not available yet |

The Android directory is source code, not an installable APK. The project is not yet published on F-Droid, and there is no supported end-user release. Developers can build a debug APK using the Android instructions above.

### Try the server prototype

On a clean Raspberry Pi OS / Debian 13 ARM64 machine, install prerequisites:

```bash
sudo apt update
sudo apt install git python3-venv python3-pip curl ca-certificates iproute2
git clone https://github.com/Z7XQ9/open-baby-monitor.git
cd open-baby-monitor
```

Review [server/install.sh](server/install.sh), [dependencies](server/requirements.txt) and the [systemd unit](server/chuvicka-server.service) before running:

```bash
sudo bash server/install.sh
curl -q -fsS http://127.0.0.1:3200/health; echo
```

The installer creates a separate service account and enables a localhost-only API. It does not configure HTTPS or your router. Do not expose this prototype to the internet. See the [server guide](server/README.md) for limitations and troubleshooting.

### Intended architecture

```mermaid
flowchart TD
    A["Android child unit"] -. "planned secure signaling" .-> S["Self-hosted server"]
    B["Android parent unit"] -. "planned secure signaling" .-> S
    C["Browser viewer (planned)"] -. "planned secure signaling" .-> S
    A -. "planned WebRTC media" .-> B
    A -. "planned WebRTC media" .-> C
```

### Development status

- [x] Android UI prototype, Czech and English
- [x] FastAPI health endpoint and fresh-install script
- [x] First clean Raspberry Pi 5 ARM64 installation test
- [x] Manual local HTTPS test with Caddy and explicitly trusted development CA (not part of installer)
- [ ] Android HTTPS connection test and custom server trust
- [ ] QR pairing, unique one-time credentials, named and revocable viewer access
- [ ] WebRTC audio/video, battery status, connection loss alarms
- [ ] Secure internet access and iOS/desktop browser viewer
- [ ] Update and uninstall scripts, reproducible releases, F-Droid
- [ ] Optional BTC / Lightning donation links

Design goals: no mandatory cloud or subscription, no media recordings, encrypted connections and explicit access control. These are goals, not security guarantees of the current prototype.

## Kde začít

**Open Baby Monitor je vyvíjená open-source chůvička s vlastním serverem. Verze 0.0.1 je pouze prototyp a nesmí se používat k hlídání dítěte.**

| Část | Kam patří | Návod |
| --- | --- | --- |
| Android aplikace | Telefon s Androidem 8 nebo novějším | [Zdrojové kódy a sestavení APK](android/README.md) |
| Server | Raspberry Pi / kompatibilní Linux | [Instalace serveru](server/README.md) |
| Webová rodičovská jednotka | iPhone, iPad, počítač | Plánováno |

Pro dítě i rodiče je plánována jedna Android aplikace s volbou režimu. Server poběží na vlastním zařízení uživatele. V budoucnu umožní bezpečné párování, správu přístupů a navázání spojení mezi telefony.

Nyní je dostupné pouze uživatelské rozhraní Androidu a testovací API. Aplikace se serverem zatím nekomunikuje. Neexistuje hotová uživatelská verze ani vydání na F-Droidu. Serverový instalátor je určen pro vývojáře a zatím nenastavuje HTTPS, firewall ani router.

Pro instalaci serverového prototypu použij výše uvedené příkazy a [samostatný návod](server/README.md). Pro sestavení Android prototypu použij [Android návod](android/README.md). Neotevírej porty prototypu do internetu.

## License / Licence

[Apache License 2.0](LICENSE).
