# Open Baby Monitor server — 0.0.12

**English** | [Čeština](README.cs.md)

Development prototype: health and first code-based pairing endpoints. No camera, microphone, recording, browser client or remote access is implemented. Do not rely on this as a baby monitor.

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

Run from the repository root. This advertises IPv4 only on Avahi-enabled local interfaces; use only on a trusted LAN, and restrict Avahi interfaces if needed. No router or firewall changes are required or made by these commands. The HTTPS endpoint must be reachable and its certificate must cover the selected address. Discovery is not authentication; the Android app still requires a trusted certificate. This does not install or change Caddy or the API. Remove the service file to withdraw the advertisement. The API version remains 0.0.3.

## Diagnose

    sudo journalctl -u chuvicka-server.service -n 50 --no-pager

If installation fails, do not rerun it blindly: partial files/account may remain. Review the error. This first installer is deliberately fresh-install only; update and uninstall tooling are not implemented yet.

## First pairing test

With the updated service running, create a private 10-minute enrollment code on the server:

    sudo -u chuvicka_api /opt/chuvicka-server/.venv/bin/python /opt/chuvicka-server/main.py --enroll-code

In Caddy expose only GET /api/v1/status and POST /api/v1/enroll, /api/v1/invite, /api/v1/redeem, /api/v1/revoke-parents to the localhost backend, in addition to the existing health endpoint. Keep verified HTTPS. In Android global settings enroll the child with this code; create a parent code on the child and redeem it on the parent. Verify both credentials. SQLite stores only token/code hashes; invitations expire after ten minutes and are consumed atomically. Revocation currently removes all parents for one child. Forgetting a credential locally does not revoke it on the server. No QR or media yet. Do not expose to the internet. Run the core transaction test from server/: /opt/chuvicka-server/.venv/bin/python -m unittest test_pairing.

## Parent roster

GET /api/v1/status now includes up to 100 authorized parent IDs for the owning child and the total count. Parents cannot obtain the roster; revoked entries are excluded. Existing databases and tokens remain valid; no new Caddy routes are needed. This is authorization, not online presence.

## Pause and resume access

Server 0.0.4 adds POST /api/v1/parent-access (JSON id and allowed boolean). Add that exact path to the existing Caddy POST allowlist. Only the owning child can change access. A paused credential is rejected until resumed; revoked credentials cannot be resumed. Existing SQLite databases gain the allowed column automatically (default true). Keep a database backup before upgrading. No live media or end-to-end cryptographic enforcement exists yet.

## Individual management and sign-out

Server 0.0.5 adds POST /api/v1/parent-manage and /api/v1/leave; add both exact paths to the Caddy POST allowlist. Names are stored in SQLite with an additive migration. Only the owning child can rename or permanently remove parents; a parent can revoke only its own token, even if paused or already revoked. Keep a database backup before upgrading. Existing tokens are preserved.

## Identity diagnostic relay

Server 0.0.6 adds POST /api/v1/identity-test; add this exact path to the Caddy POST allowlist. It relays bounded diagnostic public keys, nonces and signatures between authorized child/parent credentials. One temporary mailbox per device, expires after 120 seconds (cleaned on subsequent DB transactions). The relay cannot establish peer trust. The endpoint does not carry media or decryption keys. The additive table migration preserves existing pairings. Back up the database before upgrading.

## TLS relay diagnostic

Add POST /api/v1/tls-relay-test to the existing Caddy allowlist. One Uvicorn worker only. The relay matches active child/parent credentials and reciprocal routing labels, stores bounded opaque byte queues in RAM (64 attempts, 120-second lifetime, 128 KiB per sender), and rejects invalid sequences. It does not terminate inner TLS or store traffic in SQLite. Queues expire on subsequent requests and are cleared on restart. Not a media transport. No new dependencies.

## Audio relay experiment

Add POST /api/v1/audio-relay-test to the existing Caddy allowlist. It uses a separate in-memory relay namespace, up to 16 attempts, 120-second expiry, 2 MiB per sender and 64 KiB queued per recipient. Existing TLS diagnostic limits remain unchanged. The server forwards opaque TLS records and does not decrypt, parse or record audio. Single worker. No new dependencies or database migration. Not a production streaming server.

## Continuous audio experiment

Add POST /api/v1/audio-stream-test to the existing Caddy allowlist. It is separate from previous sample and identity endpoints. Up to 16 attempts, 64 KiB queued per recipient, 20-second idle expiry renewed by accepted requests. Per-attempt accepted exchange rate limits: 128 KiB/s and 80 requests/s, with bounded bursts. No cumulative session byte limit. Single worker. These are resource bounds, not a complete abuse defense. No media parsing, keys, files or database changes. Expired queues are removed on subsequent stream requests or restart. Not for public deployment.

## Camera relay diagnostic

Add POST /api/v1/camera-relay-test to the existing Caddy allowlist. Separate finite mailbox, up to 16 attempts, 64 KiB per-recipient queue, 12 MiB total per sender, 16,000 exchanges per attempt, fixed 120-second expiry. No camera parsing, inner TLS keys or payload files. Other relay modes unchanged. One worker. Not a complete abuse defense or public service.

## Binary preview relay

Install pinned requirements into the existing virtual environment, install main.py and the updated systemd unit, daemon-reload and restart. In Caddy add a dedicated matcher for GET /api/v1/camera-preview-ws with header Upgrade websocket, reverse_proxy to 127.0.0.1:3200, before the catch-all 404. Keep other routes and TLS unchanged. The unit bounds WebSocket messages at 32 KiB and incoming queue at eight, disables compression, and retains one worker. Up to 16 authenticated slots, 45-second match deadline, 120-second active deadline, 35-second directional idle and 12 MiB/16,000 messages per sender. No browser origins, plaintext media, disk storage or inner keys. Not for public exposure.

## Roadmap

Authenticated per-device pairing (QR and single-use credentials), explicit access revocation, secure WebRTC signaling and media, HTTPS, browser viewer, reliable disconnect alarms, installation and update testing. Do not expose this prototype to the internet.
