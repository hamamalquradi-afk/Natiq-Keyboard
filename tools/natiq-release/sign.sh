#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Run on the owner's signing host. Credentials are never Gradle inputs.
set +x
set -euo pipefail
umask 077
: "${ANDROID_HOME:?}" "${NATIQ_STORE_FILE:?}" "${NATIQ_STORE_PASSWORD:?}" "${NATIQ_KEY_ALIAS:?}" "${NATIQ_KEY_PASSWORD:?}" "${NATIQ_CERT_SHA256:?}"
tools="$ANDROID_HOME/build-tools/36.0.0"
source_apk=app/build/outputs/apk/release/NATIQ-V1.0.2-unsigned.apk
out="${1:?pass a new, private output directory outside this repository}"
expected="$(printf %s "$NATIQ_CERT_SHA256" | tr -d ':' | tr A-F a-f)"
[[ "$expected" == 493606e11b2ded557fa7ee878f932ef20e6852d7a7501acdc4923ed41f512856 ]]
[[ "$expected" =~ ^[a-f0-9]{64}$ && -s "$source_apk" && -s "$NATIQ_STORE_FILE" ]]
[[ "$(realpath "$NATIQ_STORE_FILE")" != "$(git rev-parse --show-toplevel)"/* ]]
[[ "$(realpath -m "$out")" != "$(git rev-parse --show-toplevel)"/* ]]
[[ -z "$(git status --porcelain)" ]]
mkdir "$out"
apk="$out/NATIQ-V1.0.2.apk"
"$tools/aapt2" dump badging "$source_apk" > "$out/metadata.txt"
grep -Fq "package: name='com.natiq.keyboard' versionCode='4206' versionName='1.0.2'" "$out/metadata.txt"
! grep -q '^application-debuggable' "$out/metadata.txt" || exit 1
"$tools/zipalign" -c -P 16 4 "$source_apk"
"$tools/apksigner" sign --ks "$NATIQ_STORE_FILE" --ks-key-alias "$NATIQ_KEY_ALIAS" \
  --ks-pass env:NATIQ_STORE_PASSWORD --key-pass env:NATIQ_KEY_PASSWORD --v4-signing-enabled false \
  --out "$out/pending.apk" "$source_apk"
"$tools/apksigner" verify --verbose --print-certs "$out/pending.apk" > "$out/verification.txt"
actual="$(awk '/certificate SHA-256 digest:/ {print $NF}' "$out/verification.txt")"
[[ "$actual" == "$expected" ]]
! grep -qi 'CN=Android Debug' "$out/verification.txt" || exit 1
mv "$out/pending.apk" "$apk"
git rev-parse HEAD > "$out/commit.txt"
(cd "$out" && sha256sum NATIQ-V1.0.2.apk > SHA256SUMS && stat -c %s NATIQ-V1.0.2.apk > bytes.txt)
