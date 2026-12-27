#!/data/data/com.termux/files/usr/bin/bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
umask 077
cd /sdcard/Download
expected=${1:?Expected SHA-256 of the unsigned APK}
[[ "$expected" =~ ^[a-f0-9]{64}$ ]]
key="$HOME/natiq-secure/natiq-release.p12"
cert=493606e11b2ded557fa7ee878f932ef20e6852d7a7501acdc4923ed41f512856
unsigned=NATIQ-V1.0.7-unsigned.apk
signed=NATIQ-V1.0.7-signed.apk
tmp=$(mktemp -d)
trap 'unlink "$tmp/input.apk" 2>/dev/null || :; unlink "$tmp/out.apk" 2>/dev/null || :; rmdir "$tmp" || :' EXIT
# Only use the named member. Never extract paths from another archive.
if [[ -f "$unsigned" ]] && printf '%s  %s\n' "$expected" "$unsigned" | sha256sum -c - >/dev/null; then
    cp "$unsigned" "$tmp/input.apk"
else
    for archive in *.zip *.ZIP; do
        [[ -f "$archive" ]] || continue
        if unzip -Z1 "$archive" 2>/dev/null | grep -Fx "$unsigned" >/dev/null; then
            unzip -p "$archive" "$unsigned" > "$tmp/input.apk"
            if printf '%s  %s\n' "$expected" "$tmp/input.apk" | sha256sum -c - >/dev/null; then break; fi
        fi
    done
fi
printf '%s  %s\n' "$expected" "$tmp/input.apk" | sha256sum -c -
apksigner sign --ks "$key" --ks-type PKCS12 --ks-key-alias natiq --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false --out "$tmp/out.apk" "$tmp/input.apk"
report=$(LC_ALL=C apksigner verify --verbose --print-certs "$tmp/out.apk")
report=${report//$'\r'/}
printf '%s\n' "$report"
for version in 1 2 3; do
  grep -Eiq "^Verified using v$version(\\.0)? scheme.*: true$" <<<"$report"
done
grep -Eiq '^[[:space:]]*Number of signers:[[:space:]]+1[[:space:]]*$' <<<"$report"
# Match only the certificate, never the public key or source stamp.
fingerprint=$(awk '
  { line=tolower($0) }
  line ~ /^[[:space:]]*(signer[[:space:]]+#1|v3([.]0)?[[:space:]]+signer)[[:space:]]*:?[[:space:]]+certificate[[:space:]]+sha-?256[[:space:]]+digest[[:space:]]*:/ {
    sub(/^.*digest[[:space:]]*:/,"",line)
    gsub(/[[:space:]:]/,"",line)
    if(length(line)!=64 || line ~ /[^0-9a-f]/) exit 1
    if (seen && seen != line) exit 1
    seen=line
  }
  END { if (seen) print seen
  }' <<<"$report")
[[ "$fingerprint" == "$cert" ]] || { echo 'Unexpected signing certificate' >&2; exit 1; }
cp "$tmp/out.apk" "$signed"
cmp "$tmp/out.apk" "$signed"
apksigner verify "$signed"
sha256sum "$signed"
command -v termux-open >/dev/null || exit 0
termux-open --view --content-type application/vnd.android.package-archive "$PWD/$signed"
