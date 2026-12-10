#!/usr/bin/env bash
set -euo pipefail
sha256sum -c SHA256SUMS
adb install NATIQ-Preview-V0.1.apk | tee ime-smoke.txt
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
