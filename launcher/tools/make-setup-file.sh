#!/usr/bin/env bash
# Makes a setup file for the Sessions screen of the Dusk launcher.
#
# Run this ON THE SERVER you want the phone to reach, as the user it should log in as.
# It creates a new key just for the phone, lets that key log in to this account
# (one line added to ~/.ssh/authorized_keys), and writes everything the phone needs
# into one file. Get the file onto the phone and open it from Sessions, "I have a setup file".
#
#   tools/make-setup-file.sh [output file] [address the phone should use] [name shown on the phone]
#
# The file contains a private key: treat it like a password and delete every copy once the
# phone is connected. To take the phone's access away later, delete the line ending in the
# comment this script prints from ~/.ssh/authorized_keys.
set -euo pipefail

out=${1:-dusk-setup.json}
address=${2:-}
name=${3:-$(hostname)}
comment="dusk-launcher-$(date +%Y%m%d-%H%M%S)"

if [ -z "$address" ]; then
    # Azure tells a VM its own public address; elsewhere fall back to the first local one.
    address=$(curl -s -m 3 -H Metadata:true \
        "http://169.254.169.254/metadata/instance/network/interface/0/ipv4/ipAddress/0/publicIpAddress?api-version=2021-02-01&format=text" || true)
    # No public address from Azure (it sits on a load balancer, or this is not Azure): ask the outside world.
    [ -n "$address" ] || address=$(curl -s -m 5 https://api.ipify.org || true)
    [ -n "$address" ] || address=$(hostname -I | awk '{print $1}')
fi
[ -n "$address" ] || { echo "Could not work out this server's address. Pass it as the second argument." >&2; exit 1; }

host_key_file=/etc/ssh/ssh_host_ed25519_key.pub
[ -r "$host_key_file" ] || { echo "No ed25519 host key at $host_key_file." >&2; exit 1; }

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
ssh-keygen -q -t ed25519 -N "" -C "$comment" -f "$work/key"

mkdir -p ~/.ssh && chmod 700 ~/.ssh
touch ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys
cat "$work/key.pub" >> ~/.ssh/authorized_keys

port=$(sshd -T 2>/dev/null | awk '$1=="port"{print $2; exit}' || true)
umask 077
ADDRESS=$address NAME=$name PORT=${port:-22} LOGIN=$(id -un) KEY=$work/key HOSTKEY=$host_key_file python3 - > "$out" <<'PY'
import json, os
host_key = " ".join(open(os.environ["HOSTKEY"]).read().split()[:2])
print(json.dumps({
    "dusk_setup": 1,
    "name": os.environ["NAME"],
    "host": os.environ["ADDRESS"],
    "port": int(os.environ["PORT"]),
    "user": os.environ["LOGIN"],
    "host_key": host_key,
    "private_key": open(os.environ["KEY"]).read(),
}, indent=1))
PY

echo "Wrote $out for $(id -un)@$address."
echo "Access was added to ~/.ssh/authorized_keys as the line ending: $comment"
echo "The file holds a private key. Delete it everywhere once the phone is connected."
