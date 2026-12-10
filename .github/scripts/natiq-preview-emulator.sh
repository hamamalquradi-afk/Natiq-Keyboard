#!/usr/bin/env bash
set -euo pipefail
sha256sum -c SHA256SUMS
adb install NATIQ-Preview-V0.1.1.apk | tee ime-smoke.txt
adb shell getprop ro.build.version.sdk | tr -d '\r' | tee android-api.txt
grep -Fx 31 android-api.txt
ime=''
for _ in {1..20}; do
  ime="$(adb shell ime list -a -s | tr -d '\r' | awk '/^com[.]natiq[.]keyboard\// && !found { print; found=1 }')"
  [[ -n "$ime" ]] && break
  sleep 1
done
if [[ -z "$ime" ]]; then
  adb shell ime list -a -s | tee -a ime-smoke.txt
  exit 1
fi
adb shell ime enable "$ime" | tee -a ime-smoke.txt
adb shell ime set "$ime" | tee -a ime-smoke.txt
actual="$(adb shell settings get secure default_input_method | tr -d '\r')"
printf 'Selected IME: %s\n' "$actual" | tee -a ime-smoke.txt
[[ "$actual" == "$ime" ]]
adb shell am start -W -n com.natiq.keyboard/helium314.keyboard.settings.SettingsActivity | tee -a ime-smoke.txt
grep -F 'Status: ok' ime-smoke.txt
sleep 2
adb shell pidof com.natiq.keyboard | tee -a ime-smoke.txt
printf 'Android 12 x86_64: exact signed APK installed; IME selected; settings process responding.\n' | tee -a ime-smoke.txt
adb shell cmd package query-services --brief -a android.speech.RecognitionService | tee provider-availability.txt || true

# A new emulator is used for every run. Disable all external routes before
# the first dictionary access, then prove the framework reports none after.
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
network_off() {
  local stage="$1"
  for _ in {1..30}; do
    adb shell dumpsys connectivity | tr -d '\r' > "network-$stage.txt"
    if grep -Eq '^[[:space:]]*Active default network: none[[:space:]]*$' "network-$stage.txt"; then return; fi
    sleep 1
  done
  echo "No proof of offline state at $stage" >&2
  return 1
}
network_off before
shopt -s nullglob
tests=(instrumentation/*.apk)
[[ "${#tests[@]}" -eq 1 ]]
adb install "${tests[0]}"
component="$(adb shell pm list instrumentation | tr -d '\r' | awk '/target=com[.]natiq[.]keyboard[)]/ {sub(/^instrumentation:/,""); print $1; exit}')"
[[ -n "$component" ]]
adb logcat -c
adb shell am instrument -w -r -e class helium314.keyboard.latin.NatiqDictionariesTest "$component" | tee offline-test.txt
adb logcat -d -s 'NATIQ-DICT-QA:I' '*:S' | tee native-counts.txt
adb shell dumpsys meminfo com.natiq.keyboard > memory.txt
network_off after
grep -Eq '^OK \(1 test\)' offline-test.txt
! grep -Eq 'FAILURES|INSTRUMENTATION_FAILED' offline-test.txt
