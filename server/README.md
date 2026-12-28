# Open Baby Monitor server — 0.0.1

**English** | [Čeština](README.cs.md)

Development prototype: a local health endpoint only. No pairing, camera, microphone, recording, browser client or remote access is implemented. Do not rely on this as a baby monitor.

## Install on a clean Raspberry Pi OS / Debian 13 ARM64 system

Prerequisites: Python 3 (with venv), git, curl, ca-certificates, iproute2 and systemd. Install OS updates separately. These dependency versions were taken from the initial manual prototype; the automated installer passed its first clean Raspberry Pi 5 / Debian 13 ARM64 test with Python 3.13.5 on 2026-12-25. This is a single environment test, not broad compatibility validation. Dependency hashes and cross-platform validation are future work.

From the repository root, review server/install.sh, server/requirements.txt and server/chuvicka-server.service, then run:

    sudo bash server/install.sh

The installer refuses to overwrite an existing installation or account, uses a dedicated non-login service account, a root-owned application directory and isolated Python virtual environment. It creates a systemd unit and checks health before enabling startup at boot. It does not configure Caddy, the firewall or router, and binds only to 127.0.0.1:3200. No domain or credentials are hard-coded.

## Verify

    systemctl status chuvicka-server.service --no-pager
    curl -q -fsS http://127.0.0.1:3200/health; echo
    sudo ss -ltnp 'sport = :3200'

## Optional local discovery (HTTPS already configured)

For an existing Caddy HTTPS endpoint on TCP 443, install Avahi and advertise the service on the local network:

    sudo apt install avahi-daemon avahi-utils
    sudo install -m 0644 server/open-baby-monitor.service.xml /etc/avahi/services/open-baby-monitor.service
    avahi-browse -rt _obm._tcp

Run from the repository root. This advertises IPv4 only on Avahi-enabled local interfaces; use only on a trusted LAN, and restrict Avahi interfaces if needed. No router or firewall changes are required or made by these commands. The HTTPS endpoint must be reachable and its certificate must cover the selected address. Discovery is not authentication; the Android app still requires a trusted certificate. This does not install or change Caddy or the API. Remove the service file to withdraw the advertisement. The API version remains 0.0.1.

## Diagnose

    sudo journalctl -u chuvicka-server.service -n 50 --no-pager

If installation fails, do not rerun it blindly: partial files/account may remain. Review the error. This first installer is deliberately fresh-install only; update and uninstall tooling are not implemented yet.

## Roadmap

Authenticated per-device pairing (QR and single-use credentials), explicit access revocation, secure WebRTC signaling and media, HTTPS, browser viewer, reliable disconnect alarms, installation and update testing. Do not expose this prototype to the internet.
