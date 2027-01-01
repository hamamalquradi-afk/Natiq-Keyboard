#!/usr/bin/env bash
set -euo pipefail
shopt -s nullglob
expected_api="${1:-}"
case "$expected_api" in
    26|31|35) ;;
    *) printf 'Expected Android API 26, 31 or 35, got %s\n' "$expected_api" >&2; exit 2 ;;
esac
dir=natiq-clipboard-android-evidence
mkdir -p "$dir"
actual_api="$(adb shell getprop ro.build.version.sdk | tr -d '\r')"
actual_abi="$(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
printf 'source=%s\nrun=%s\n%s\n%s\n' "$GITHUB_SHA" "$GITHUB_RUN_ID" "$actual_api" "$actual_abi" | tee "$dir/runtime.txt"
if [[ "$actual_api" != "$expected_api" || "$actual_abi" != x86_64 ]]; then
    printf 'Unexpected emulator: API %s, ABI %s (expected API %s x86_64)\n' \
        "$actual_api" "$actual_abi" "$expected_api" >&2
    exit 1
fi
# Record the observed emulator memory, not only the requested AVD setting.
adb shell cat /proc/meminfo | tr -d '\r' |
    awk '/^(MemTotal|MemAvailable|SwapTotal):/' > "$dir/emulator-memory.txt"
apps=(app/build/outputs/apk/preview/*.apk)
tests=(app/build/outputs/apk/androidTest/preview/*.apk)
[[ "${#apps[@]}" -eq 1 && "${#tests[@]}" -eq 1 ]]
if [[ "$actual_api" == 31 ]]; then
    adb install "$RUNNER_TEMP/natiq-platform-fixtures/prior106.apk" | tee "$dir/install.txt"
    adb install "${tests[0]}" | tee -a "$dir/install.txt"
    # Use Android’s normal active-IME access to the system personal dictionary.
    upgrade_ime="$(adb shell ime list -a -s | tr -d "\r" | grep "^com[.]natiq[.]keyboard/")"
    adb shell ime enable "$upgrade_ime"
    adb shell ime set "$upgrade_ime"
    [[ "$(adb shell settings get secure default_input_method | tr -d "\r")" == "$upgrade_ime" ]]
    for stage in seed checkpoint verify; do
        if [[ "$stage" == checkpoint ]]; then
            adb install -r "$RUNNER_TEMP/natiq-platform-fixtures/prior107.apk" | tee -a "$dir/install.txt"
        fi
        if [[ "$stage" == verify ]]; then
            adb install -r "${apps[0]}" | tee -a "$dir/install.txt"
        fi
        adb shell am instrument -w -r -e class helium314.keyboard.latin.NatiqUpgradeTest -e upgrade "$stage" \
            com.natiq.keyboard.test/androidx.test.runner.AndroidJUnitRunner | tr -d '\r' | tee "$dir/upgrade-$stage-instrumentation.txt"
        grep -Fx 'OK (1 test)' "$dir/upgrade-$stage-instrumentation.txt"
        adb logcat -d -s NatiqUpgradeFixture:I > "$dir/upgrade-$stage-provider.txt"
    done
else
    adb install "${apps[0]}" | tee "$dir/install.txt"
    adb install "${tests[0]}" | tee -a "$dir/install.txt"
fi
# Android may publish the test runner and IME asynchronously after adb reports
# a successful install. Wait for both exact registrations, not for test failures.
expected_component=com.natiq.keyboard.test/androidx.test.runner.AndroidJUnitRunner
component=
ime=
for ((attempt=1; attempt<=6; attempt++)); do
    state="$(timeout 4s adb get-state 2>/dev/null || true)"
    if [[ "$state" == device ]]; then
        component="$(timeout 4s adb shell pm list instrumentation 2>/dev/null | tr -d '\r' |
            awk '/target=com[.]natiq[.]keyboard[)]/ {sub(/^instrumentation:/,""); print $1}' || true)"
        ime="$(timeout 4s adb shell ime list -a -s 2>/dev/null | tr -d '\r' |
            grep '^com[.]natiq[.]keyboard/' || true)"
    else
        component=
        ime=
    fi
    runner_ready=0
    ime_ready=0
    [[ "$component" == "$expected_component" ]] && runner_ready=1
    [[ "$ime" != *$'\n'* && -n "$ime" ]] && ime_ready=1
    printf 'attempt=%s device=%s runner=%s ime=%s\n' \
        "$attempt" "${state:-unavailable}" "$runner_ready" "$ime_ready" | tee -a "$dir/install-registration.txt"
    if [[ "$runner_ready" == 1 && "$ime_ready" == 1 ]]; then break; fi
    sleep 1
done
if [[ "$runner_ready" != 1 || "$ime_ready" != 1 ]]; then
    printf 'NATIQ instrumented installation did not register correctly on API %s.\n' "$actual_api" >&2
    exit 1
fi
# The runner quits on the first invalid stage. Collect scoped device diagnostics
# before returning failure, including if instrumentation crashes before any test.
capture_platform_failure() {
    local stage="$1"
    # These logs come only from the disposable emulator with synthetic fixtures.
    adb logcat -b crash -d -v threadtime > "$dir/$stage-crash.txt" || true
    adb logcat -b events -d -v threadtime -s am_crash am_anr am_kill am_proc_died |
        grep -F 'com.natiq.keyboard' > "$dir/$stage-process-events.txt" || true
    adb shell dumpsys activity exit-info com.natiq.keyboard > "$dir/$stage-exit-info.txt" || true
    # Distinguish a deliberate app process exit from an unexplained OS signal.
    adb logcat -b main -d -v threadtime -s SystemBroadcastReceiver Process LatinIME |
        awk '/Killing my process: pid=|Sending signal[.] PID:|Boot has been completed|System locale changed|Package has been replaced: com[.]natiq[.]keyboard/' |
        tail -80 > "$dir/$stage-shutdown.txt" || true
    # Preserve package-scoped lifecycle traces and Android's low-memory daemon output.
    adb logcat -b main -b system -d -v threadtime -s ActivityManager ActivityTaskManager AndroidRuntime Zygote lmkd |
        awk '/com[.]natiq[.]keyboard|ConfirmDeviceCredential|[[:space:]]lmkd[[:space:]]*:/' |
        tail -160 > "$dir/$stage-system.txt" || true
    printf 'Stage %s failed on API %s; inspect its device diagnostics.\n' "$stage" "$actual_api" >&2
}
run_platform_suite() {
    local stage="$1" test_class="$2" count="$3" output="$dir/$1.txt" noun=tests
    if [[ "$count" -eq 1 ]]; then noun=test; fi
    if adb shell am instrument -w -r -e class "$test_class" "$component" |
            tr -d '\r' | tee "$output" &&
        grep -Fxq "OK ($count $noun)" "$output" &&
        ! grep -Eq 'FAILURES|INSTRUMENTATION_FAILED|INSTRUMENTATION_RESULT: shortMsg=' "$output"; then
        return 0
    fi
    capture_platform_failure "$stage"
    return 1
}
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

# These tests run with NATIQ configured as the active keyboard, as during normal use.
# Do not overlap cold-start instrumentation with its inactive-IME shutdown path.
platform_failed=0
run_platform_suite translation-instrumentation helium314.keyboard.latin.NatiqTranslationPlatformTest 1 || platform_failed=1
adb logcat -d -s NATIQ-MT-QA:I > "$dir/translation-timings.txt"
run_platform_suite archive-art helium314.keyboard.latin.NatiqArchivePlatformTest 7 || platform_failed=1
run_platform_suite offline-dictionaries helium314.keyboard.latin.NatiqDictionariesTest 2 || {
    adb logcat -d -s NATIQ-DICT-QA:I DictionaryFactory:E DictionaryInfoUtils:E > "$dir/dictionary-diagnostics.txt"
    platform_failed=1
}
adb logcat -d -s NATIQ-DICT-QA:I > "$dir/dictionary-timings.txt"
run_platform_suite instrumentation helium314.keyboard.latin.NatiqClipboardPlatformTest 10 || platform_failed=1
adb logcat -d -s NATIQ-DICT-QA:I > "$dir/field-timings.txt"
run_platform_suite writing-instrumentation helium314.keyboard.latin.NatiqWritingPlatformTest 2 || platform_failed=1

# A fresh disposable emulator has no device credential. Prevent screen timeout
# during the touch suite and dismiss only the ordinary platform lockscreen.
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard

# Keep all fifteen editor/writing cases in one instrumented process: Android
# force-stops the selected IME between invocations. The clear-history method is
# last by name, so a failure cannot contaminate later touch cases.
ime_class=helium314.keyboard.latin.NatiqClipboardImeTest
output="$dir/ime-instrumentation.txt"
ime_failed=0
if ! adb shell am instrument -w -r -e class "$ime_class" "$component" | tr -d '\r' | tee "$output"; then
    ime_failed=1
fi
grep -Fxq 'OK (17 tests)' "$output" || ime_failed=1
! grep -Eq 'FAILURES|INSTRUMENTATION_FAILED' "$output" || ime_failed=1
for name in inlineEditorProtectsHostAndPastesOnlySelection writingSelectsCompletionsAndPredictsAcrossSpace translationReplacesOnlyItsOwnHostRange fieldCtrlActionsOperateOnMixedHostText clipboardTileInsertsIntoAnotherPackageAndReturnsToAlphabet editedClipboardTilePastesTheNewMultilingualTextWithoutOldContent protectedImageTileGrantsTheNativeReceiverTheOriginalPng typingModesKeepTheEditorTextAndCaret writingDiacriticsInsertCombiningMarksWithoutTheDisplayCircle decorationPreviewReplacesOnlyTheSelectedTextInTheHost emojiFavoritesAddReopenInsertAndRemoveThroughSearch writingShortcutsSelectAllInTheHostWithoutLeakingCtrl writingUndoAndRedoButtonsRestoreSupportedHostText writingUsesChosenNumeralsWithoutLeavingArabic writingUsesSingleGraphemeStepsDuringTouchSwipes writingWithPrivateInputKeepsMarkedAndProtectedCopiesOutOfHistory zzClearingClipboardHistoryKeepsPinnedTextAndAndroidClipboard; do
    # Require a successful status for each individually named case, not just the summary.
    awk -v test="$name" '
        $0 == "INSTRUMENTATION_STATUS: test=" test { matching=1 }
        /^INSTRUMENTATION_STATUS_CODE:/ {
            if (matching && $2 == 0) matched=1
            matching=0
        }
        END { exit !matched }
    ' "$output" || ime_failed=1
done
adb logcat -d -s NatiqImeFixture:I > "$dir/ime-receiver-logcat.txt"
if [[ "$ime_failed" -ne 0 ]]; then
    # This disposable emulator has no personal apps or data; the host contains
    # only hardcoded synthetic input. Capture a failed selector rather than guessing
    # from the IME window type alone. Never capture a screenshot on a successful run.
    if grep -Fq 'No visible keyboard mode ' "$output"; then
        adb pull /data/local/tmp/natiq-modes-failure.png "$dir/ime-modes-failure.png" ||
            rm -f "$dir/ime-modes-failure.png"
        adb shell rm -f /data/local/tmp/natiq-modes-failure.png
    fi
    adb logcat -d -s emoji-search:D > "$dir/emoji-search-lifecycle.txt"
    adb logcat -b crash -d > "$dir/ime-fixture-crash.txt"
    # Preserve foreground window/lockscreen state, not editor text or a screen image.
    adb shell dumpsys window | tr -d '\r' |
        grep -E 'mCurrentFocus=|mFocusedApp=|mShowingLockscreen=|mKeyguardShowing=' |
        head -24 > "$dir/ime-foreground.txt" || true
    # Retain only state booleans, never editor or input text.
    adb shell dumpsys input_method | grep -E '^[[:space:]]*(mShowRequested|mInputShown|mWindowVisible|mShowExplicitlyRequested|mShowForced)=(true|false)([[:space:]]|$)' \
        > "$dir/ime-visibility.txt" || true
fi
settings_failed=0
settings_test_class=helium314.keyboard.latin.NatiqClipboardSettingsTest
run_platform_suite settings-instrumentation "$settings_test_class#settingsSearchShowsOnlyMatchingArabicAndEnglishClipboardRows" 1 ||
    settings_failed=1
# Use a new instrumentation session so a partially opened folder dialog cannot
# affect the independently verified bilingual search (or vice versa).
run_platform_suite folder-instrumentation "$settings_test_class#settingsCreatesAndKeepsClipboardFolderAssignmentAcrossActivityRestart" 1 ||
    settings_failed=1
run_platform_suite edit-instrumentation "$settings_test_class#settingsEditsASelectedSavedTextWithoutRetainingAnOldCopy" 1 ||
    settings_failed=1
run_platform_suite themes-instrumentation "$settings_test_class#settingsFiltersInstalledThemesWithoutChangingCurrentTheme" 1 ||
    settings_failed=1
run_platform_suite theme-favorites-instrumentation "$settings_test_class#settingsKeepsFavoriteThemesAcrossReopeningWithoutApplyingThem" 1 ||
    settings_failed=1
run_platform_suite theme-preview-instrumentation "$settings_test_class#settingsPreviewsPaletteBeforeExplicitlyApplyingIt" 1 ||
    settings_failed=1
run_platform_suite theme-reset-instrumentation "$settings_test_class#settingsRestoresOnlyConfirmedNatiqAppearanceDefaults" 1 ||
    settings_failed=1
run_platform_suite theme-background-instrumentation "$settings_test_class#backgroundImportKeepsExistingImageUnlessReplacementIsValid" 1 ||
    settings_failed=1
run_platform_suite theme-opacity-instrumentation "$settings_test_class#backgroundOpacityBlendsWithPaletteAndKeepsTheOriginalImage" 1 ||
    settings_failed=1
run_platform_suite theme-brightness-instrumentation "$settings_test_class#backgroundBrightnessCombinesWithOpacityWithoutEditingTheImage" 1 ||
    settings_failed=1
run_platform_suite theme-photo-fit-instrumentation "$settings_test_class#backgroundSizingFitsAndCropsWithoutStretchingEitherOrientation" 1 ||
    settings_failed=1
run_platform_suite theme-photo-preview-instrumentation "$settings_test_class#settingsShowsCurrentBackgroundPreviewWithoutChangingTheSavedPhoto" 1 ||
    settings_failed=1
run_platform_suite theme-bundled-instrumentation "$settings_test_class#twelveBundledNatiqPalettesAreDistinctReadableAndAvailableOffline" 1 ||
    settings_failed=1
share_failed=0
run_platform_suite share-instrumentation helium314.keyboard.latin.NatiqClipboardSharePlatformTest 1 ||
    share_failed=1

# Real content and rendered UI on disposable emulators only, after the original isolation tests.
recovery=helium314.keyboard.latin.NatiqRecoveryTest
if [[ "$actual_api" == 31 ]]; then
    run_platform_suite live-art-instrumentation "$recovery#downloadProductionArt" 1 || platform_failed=1
    run_platform_suite live-mt-instrumentation "$recovery#downloadProductionPacks" 1 || platform_failed=1
    adb shell svc wifi disable
    adb shell svc data disable
    adb shell cmd connectivity airplane-mode enable
    sleep 4
    run_platform_suite offline-mt-instrumentation "$recovery#offlineBothDirections" 1 || platform_failed=1
fi
run_platform_suite gallery-instrumentation "$recovery#repeatedGallery" 1 || platform_failed=1
if [[ "$actual_api" == 31 ]]; then
    mkdir -p natiq-models
    for pair in aren enar; do
        adb exec-out run-as com.natiq.keyboard cat "cache/$pair.natiq" > "natiq-models/$pair.natiq"
        test -s "natiq-models/$pair.natiq" || platform_failed=1
    done
    (cd natiq-models && sha256sum *.natiq > SHA256SUMS)
    run_platform_suite offline-art-instrumentation "$recovery#applyWhileOffline" 1 || platform_failed=1
    adb shell cmd connectivity airplane-mode disable
    adb shell svc wifi enable
    adb shell svc data enable
    run_platform_suite rendered-instrumentation "$recovery#renderedPages" 1 || platform_failed=1
fi
mkdir -p "$dir/screens"
while read -r image; do
    [[ "$image" =~ ^nr-[a-z0-9_-]+[.]jpg$ ]] || continue
    adb exec-out run-as com.natiq.keyboard cat "cache/$image" > "$dir/screens/$image"
done < <(adb shell run-as com.natiq.keyboard ls cache | tr -d '\r')
test -s "$dir/screens/nr-gallery.jpg" || platform_failed=1

# Authenticate through Android Settings, not by writing NATIQ lock state.
# Owner decision 2026-12-12: this feature is optional, not a phase gate.
# Keep the exact test and record failures separately from the required result.
credential_status=FAIL
if adb shell locksettings set-pin 735190 >/dev/null 2>&1 &&
    run_platform_suite credential-instrumentation helium314.keyboard.latin.NatiqClipboardCredentialTest 1 &&
    awk '
        $0 == "INSTRUMENTATION_STATUS: test=systemCredentialCancelsRejectsAndUnlocksClipboard" { matching=1 }
        /^INSTRUMENTATION_STATUS_CODE:/ {
            if (matching && $2 == 0) passed=1
            matching=0
        }
        END { exit !passed }
    ' "$dir/credential-instrumentation.txt"; then
    credential_status=PASS
fi
adb logcat -d -s NatiqCredentialFixture:I > "$dir/credential-input-logcat.txt" || :
printf 'optional_device_credential=%s\n' "$credential_status" | tee "$dir/optional-credential-result.txt"
if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then
    printf '### API %s optional clipboard device credential: %s\n' "$actual_api" "$credential_status" >> "$GITHUB_STEP_SUMMARY"
fi
if [[ "$credential_status" == FAIL ]]; then
    echo '::warning::Optional clipboard device credential verification failed; check its separate evidence.'
fi
[[ "$platform_failed" -eq 0 && "$ime_failed" -eq 0 && "$settings_failed" -eq 0 && "$share_failed" -eq 0 ]]
