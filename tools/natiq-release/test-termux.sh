#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Test the actual verification block using synthetic apksigner output. No keys.
set -euo pipefail
cd "$(dirname "$0")"
cert=$(sed -n 's/^cert=//p' termux.sh)
[[ "$cert" =~ ^[0-9a-f]{64}$ ]]
verification=$(sed -n '/^report=\$/{ /LC_ALL/d; :again; p; /Unexpected signing certificate/q; n; b again; }' termux.sh)
[[ "$verification" == *'Unexpected signing certificate'* ]]
check_report() {
    report=$(printf 'Verified using v%s scheme: true\r\n' 1 2 3
        printf 'Number of signers: %s\r\nSigner #1 certificate SHA-256 digest: %s\r\nSigner #1 public key SHA-256 digest: aabb\r\n' "$1" "$2")
    cert="$cert" report="$report" bash -eu -o pipefail -c "$verification" >/dev/null 2>&1
}
check_report 1 "$cert"
check_report 1 "$(sed 's/../&:/g;s/:$//' <<<"${cert^^}")"
if check_report 2 "$cert" || check_report 1 "${cert:1}" || check_report 1 "0${cert:1}"; then exit 1; fi
echo "5 signer checks passed"
