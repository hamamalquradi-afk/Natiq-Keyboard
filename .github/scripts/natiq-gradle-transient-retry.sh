#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Retry the original Gradle command just once, only on Maven Central rate limiting.
set -euo pipefail
[[ $# -gt 0 ]]
log="$(mktemp)"
started="$(mktemp)"
trap 'rm -f "$log" "$started"' EXIT

is_maven_rate_limited() {
    if grep -Eq 'Could not GET .*https://repo[.]maven[.]apache[.]org/maven2/.*status code 429' "$log"; then
        return 0
    fi
    # Robolectric resolves its runtime separately. Gradle prints only the
    # fetcher stack summary; the request URL and response code live in JUnit XML.
    local reports=app/build/test-results/testPreviewUnitTest
    [[ -d "$reports" ]] && grep -Fq 'MavenArtifactFetcher.java:' "$log" || return 1
    local matches
    matches="$(find "$reports" -maxdepth 1 -type f -name 'TEST-*.xml' -newer "$started" \
        -exec grep -lE 'HTTP response code: 429 for URL: https://(repo1[.]maven[.]org|repo[.]maven[.]apache[.]org)/maven2/org/robolectric/android-all-instrumented/' {} +)"
    [[ -n "$matches" ]]
}

for attempt in 1 2; do
    touch "$started"
    if "$@" 2>&1 | tee "$log"; then
        exit 0
    else
        statuses=("${PIPESTATUS[@]}")
    fi
    if [[ "${statuses[1]}" -ne 0 ]]; then
        exit "${statuses[1]}"
    fi
    if [[ "$attempt" -eq 2 ]] ||
        ! is_maven_rate_limited; then
        exit "${statuses[0]}"
    fi
    printf 'Maven Central returned HTTP 429; retrying the unchanged command once after 45 seconds.
' >&2
    sleep 45
done
