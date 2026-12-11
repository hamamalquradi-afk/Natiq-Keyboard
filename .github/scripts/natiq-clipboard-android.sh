#!/usr/bin/env bash
set -euo pipefail
shopt -s nullglob
dir=natiq-clipboard-android-evidence
mkdir -p "$dir"
{ printf 'source=%s\nrun=%s\n' "$GITHUB_SHA" "$GITHUB_RUN_ID"; adb shell getprop ro.build.version.sdk; adb shell getprop ro.product.cpu.abi; } | tr -d '\r' | tee "$dir/runtime.txt"
grep -Fx 31 "$dir/runtime.txt"
grep -Fx x86_64 "$dir/runtime.txt"
apps=(app/build/outputs/apk/preview/*.apk)
tests=(app/build/outputs/apk/androidTest/preview/*.apk)
[[ "${#apps[@]}" -eq 1 && "${#tests[@]}" -eq 1 ]]
adb install "${apps[0]}" | tee "$dir/install.txt"
adb install "${tests[0]}" | tee -a "$dir/install.txt"
component="$(adb shell pm list instrumentation | tr -d '\r' | awk '/target=com[.]natiq[.]keyboard[)]/ {sub(/^instrumentation:/,""); print $1}')"
[[ "$component" == com.natiq.keyboard.test/androidx.test.runner.AndroidJUnitRunner ]]
adb shell am instrument -w -r -e class helium314.keyboard.latin.NatiqClipboardPlatformTest "$component" | tr -d '\r' | tee "$dir/instrumentation.txt"
grep -Eq '^OK \(5 tests\)$' "$dir/instrumentation.txt"
! grep -Eq 'FAILURES|INSTRUMENTATION_FAILED' "$dir/instrumentation.txt"
adb shell am instrument -w -r -e class helium314.keyboard.latin.NatiqWritingPlatformTest "$component" | tr -d '\r' | tee "$dir/writing-instrumentation.txt"
grep -Eq '^OK \(2 tests\)$' "$dir/writing-instrumentation.txt"
! grep -Eq 'FAILURES|INSTRUMENTATION_FAILED' "$dir/writing-instrumentation.txt"
ime="$(adb shell ime list -a -s | tr -d '\r' | grep '^com[.]natiq[.]keyboard/')"
[[ "$ime" != *$'\n'* && -n "$ime" ]]
adb shell ime enable "$ime" | tee "$dir/ime-selection.txt"
adb shell ime set "$ime" | tee -a "$dir/ime-selection.txt"
selected="$(adb shell settings get secure default_input_method | tr -d '\r')"
[[ "$selected" == "$ime" ]]
printf 'selected=%s\n' "$selected" | tee -a "$dir/ime-selection.txt"
# The disposable emulator may enumerate a hardware keyboard; test the visible soft IME.
adb shell settings put secure show_ime_with_hard_keyboard 1
show_ime="$(adb shell settings get secure show_ime_with_hard_keyboard | tr -d '\r')"
[[ "$show_ime" == 1 ]]
printf 'show_ime_with_hard_keyboard=%s\n' "$show_ime" | tee -a "$dir/ime-selection.txt"

# Each fixture gets a fresh instrumentation runner and reports independently.
# Render both results before evaluating success so neither failure hides the other.
ime_failed=0
for name in clipboardTileInsertsIntoAnotherPackageAndReturnsToAlphabet protectedImageTileGrantsTheNativeReceiverTheOriginalPng; do
    output="$dir/ime-$name.txt"
    if ! adb shell am instrument -w -r -e class "helium314.keyboard.latin.NatiqClipboardImeTest#$name" "$component" | tr -d '\r' | tee "$output"; then
        ime_failed=1
    fi
    if ! grep -Eq '^OK \(1 test\)$' "$output" || grep -Eq 'FAILURES|INSTRUMENTATION_FAILED' "$output"; then
        ime_failed=1
    fi
done
adb logcat -d -s NatiqImeFixture:I > "$dir/ime-receiver-logcat.txt"
if [[ "$ime_failed" -ne 0 ]]; then
    # Crash buffer belongs to this clean disposable emulator; both fixtures use only synthetic fixtures.
    adb logcat -b crash -d > "$dir/ime-fixture-crash.txt"
fi
[[ "$ime_failed" -eq 0 ]]
