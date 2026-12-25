#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
set -Eeuo pipefail

app_dir=/opt/chuvicka-server
unit=/etc/systemd/system/chuvicka-server.service
account=chuvicka_api
src="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"

die() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }
[[ $EUID -eq 0 ]] || die 'Run with sudo bash server/install.sh.'
for cmd in python3 curl ss systemctl systemd-analyze useradd getent install; do
    command -v "$cmd" >/dev/null || die "Missing prerequisite: $cmd"
done
for file in main.py requirements.txt chuvicka-server.service; do
    [[ -f "$src/$file" && ! -L "$src/$file" ]] || die "Missing or unexpected file: $file"
done
[[ ! -e "$app_dir" && ! -L "$app_dir" ]] || die "$app_dir already exists; refusing to overwrite."
[[ ! -e "$unit" && ! -L "$unit" ]] || die "$unit already exists; refusing to overwrite."
if getent passwd "$account" >/dev/null || getent group "$account" >/dev/null; then
    die "Account or group $account already exists; refusing to overwrite."
fi
if systemctl cat chuvicka-server.service >/dev/null 2>&1; then
    die 'A service with this name already exists.'
fi
[[ -z "$(ss -H -ltn 'sport = :3200')" ]] || die 'TCP port 3200 is already in use.'

# Do not modify the OS package manager, network, proxy or other applications.
# Preserve a failed installation for inspection rather than deleting files automatically.
trap 'printf "\nInstallation failed. No existing installation was overwritten. Inspect the error and any new files before retrying.\n" >&2' ERR

useradd --system --user-group --home-dir /nonexistent --shell /usr/sbin/nologin "$account"
install -d -o root -g root -m 0755 "$app_dir"
install -o root -g root -m 0644 "$src/main.py" "$src/requirements.txt" "$app_dir/"
python3 -m venv "$app_dir/.venv"
# Build/install from pinned wheels without changing system Python.
# Use the official Python Package Index; ignore inherited pip settings.
env -i PATH=/usr/bin:/bin HOME=/root PIP_CONFIG_FILE=/dev/null "$app_dir/.venv/bin/python" -m pip install --no-cache-dir --only-binary=:all: --index-url https://pypi.org/simple -r "$app_dir/requirements.txt"
"$app_dir/.venv/bin/python" -m pip check
install -o root -g root -m 0644 "$src/chuvicka-server.service" "$unit"
systemd-analyze verify "$unit"
systemctl daemon-reload
systemctl start chuvicka-server.service
if ! curl --fail --silent --show-error --retry 5 --retry-connrefused --retry-delay 1 --max-time 5 http://127.0.0.1:3200/health; then
    systemctl stop chuvicka-server.service
    die 'Health check failed. Inspect journalctl -u chuvicka-server.service.'
fi
printf '\n'
systemctl enable chuvicka-server.service
printf 'Installed. Service is available on localhost only (127.0.0.1:3200).\n'
