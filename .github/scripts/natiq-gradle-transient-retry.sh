#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Retry the original Gradle command just once, only on Maven Central rate limiting.
set -euo pipefail
[[ $# -gt 0 ]]
log="$(mktemp)"
trap 'rm -f "$log"' EXIT
for attempt in 1 2; do
    if "$@" 2>&1 | tee "$log"; then
        exit 0
    else
        statuses=("${PIPESTATUS[@]}")
    fi
    if [[ "${statuses[1]}" -ne 0 ]]; then
        exit "${statuses[1]}"
    fi
    if [[ "$attempt" -eq 2 ]] ||
        ! grep -Eq 'Could not GET .*https://repo[.]maven[.]apache[.]org/maven2/.*status code 429' "$log"; then
        exit "${statuses[0]}"
    fi
    printf 'Maven Central returned HTTP 429; retrying the unchanged command once after 45 seconds.
' >&2
    sleep 45
done
