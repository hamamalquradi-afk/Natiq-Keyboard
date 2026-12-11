# NATIQ — V1 current execution checkpoint

2026-12-10 · F1 active · base 9650a306a24e4ab6e04ee44cee2889c90f94bb88 · branch integration/natiq-v1.0-simple-first

- Main bdb2eeaff66d0603c4927c65e159a906c6a1e9b1 unchanged. Historical P00 is not accepted; official recovery and this integration remain isolated.
- Scope reconciled from PR #2 at 41e56f8d87d544af2ad0c3f0a7c82d8ff1d8bc03; 346 IDs, 247 V1, 99 V2. Only UI-045 added. Four consolidated phases; no intermediate release APK.
- Preview run 48637101174: APK build and Android 12 offline dictionary test succeeded; JVM 179 pass, 5 inherited failures, 0 skipped. These results are evidence on the Preview base only.
- F1 checkpoint: contextual Enter dispatch and suggestion strip improvements implemented. 10/10 focused tests passed, 0 failed/skipped (local cloud JVM and Robolectric, API 36). The layout fixture verified rendering and selecting the 50th candidate in both LTR and RTL; the supplied test candidates are synthetic, not dictionary accuracy or phone evidence. Original Preview dictionary assets were reused and matched the prior APK SHA-256. No new APK was built.
- GitHub Actions run [48655182400](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48655182400) independently passed the same 10 focused checks on e0dbb341; exact test XML verified. Two more local checks passed for README paths and the mixed-format dictionary catalog. The old layout-editor link returned 404 and was replaced by the author's verified upstream discussion. Full live-link and release regression gates remain pending.
- A broader focused regression run reported 72/73 pass; original `insertLetterIntoWordHangulFails` remains unresolved and its assertions were not changed. The other historical failures remain unclosed.
- Next F1 work: system speech lifecycle and editing/latency, toolbar and personal vocabulary; actual-device and broader acceptance evidence remain pending. No phase has passed.
- F2 translation provider remains blocked pending a compliant, free provider. Continue scoped, independent work without using unapproved endpoints.

## F1 continuation — December 10, 2026

- Verified starting branch HEAD `ff704ef2e75bfa28e9105a65c182488c7bc63641`, CI [48656202210](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48656202210) passed the prior focused scope.
- VOICE-015 implementation: ordinary manual typing pauses the recognizer, preserves visible text and invalidates old callbacks, then re-anchors in the same eligible editor after typing settles. Enter and system actions are not resumed as typing. Lock/permission/editor gates still apply. Real microphone lifecycle and startup timings require Android/device validation; no F1 acceptance claim.
- Personal vocabulary: provider reads run away from the UI thread, search filters the current locale snapshot, and empty/populated cursors close correctly. Existing provider schema and write path are unchanged.
- Restored the original failing trailing emoji modifier assertion without disabling it; preserved valid combined emoji coverage.
- Exact local focused Gradle result: **34 passed, 0 failed, 0 skipped** (5 InputLogic, 7 voice, 18 StringUtils, 2 dictionary cursor, 2 doc/catalog tests; no APK). Integration CI is configured for the same scope. Full live-link, Hangul mid-word, real voice, toolbar customization and broader F1 gates remain open.
- F1 Hangul regression: with the correct keyboard script, inserting inside an existing composition reproduced append-at-end and caret movement rather than suffix loss. The original editor assertions now pass, with added checks that the right-hand text survives and the new syllable composes at the insertion point. The fix finishes the earlier Hangul span before a letter is processed at an interior caret.
- Exact local targeted XML for the combined source: 98 passed / 0 failed / 0 skipped (69 InputLogic, 7 voice, 18 StringUtils, 2 doc/catalog, 2 vocabulary). The console reported one background-worker uncaught-handler message without a stack in the broader run; a separate three-test Korean run was clean. Review runner logs before declaring broader acceptance. Prior checkpoint [CI 48663207102](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48663207102) validates the voice/Unicode/vocabulary revision separately.
- Next eligible step: verify existing toolbar management (ordering, pinning, restoring defaults) before changing it, then address remaining personal vocabulary and live-link/physical verification. Translation has no approved provider yet; V1 is not release-ready.

## F1 continuation 003 — toolbar and privacy verification

- Verified incoming integration HEAD `6ab20271155697c446b751d9443dc84e099e624a` and [run 48663992956](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48663992956): downloaded XML shows 98 passed, zero skipped or failed, including the Hangul mid-word fix. The old workflow was allowed to complete; the integration workflow now queues a new checkpoint rather than canceling a valid running job.
- Reused the existing reorder, visibility and pin controls. Restoring defaults now invokes the same live refresh as saving custom order. Preview toolbar/pinned rows respect the configured RTL/LTR direction without moving the microphone shell; a legacy clipboard toolbar can recover the default Close History control without overriding explicit choices.
- Added verification for ordering, visibility and pin persistence, default restoration, and real View RTL/LTR toggling in Robolectric. Sensitive editor fixtures check blocked microphone eligibility and no personalized learning while normal typing continues. Arabic and English ranking and prediction checks use synthetic dictionary fixtures; this is not real-device correction quality or microphone verification.
- Exact local targeted result: **133 passed, 0 failures, 0 skipped** (NatiqPersonalDictionaryTest 2; XLinkTest 2; StringUtilsTest 18; NatiqVoiceTextTest 7; InputLogicTest 71; SuggestTest 30; NatiqToolbarPreferencesTest 3). No APK assembled. Existing dictionary assets were reused and checked against the previous APK evidence.
- Next F1 work: verify personal vocabulary write/edit/delete and locale handling through the existing provider, and run outstanding live documentation/catalog checks separately from deterministic tests. Physical microphone/latency and production acceptance remain pending; no F2 transition claimed.

## F1 direct second round — personal dictionary writes

- Starting checkpoint `dec067e38fe0059d9369ea5479b7ad4c6a31bbef`: [GitHub run 48665286599](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48665286599) completed successfully. Exact downloaded XML showed 133 passed, zero skipped or failed.
- Fixed the edit path that deleted the original record before attempting the replacement: edit now updates the selected Android UserDictionary row in place; delete also targets only that row. New words still use the existing Android add API. Preserved ID, language/global locale, frequency, shortcuts, and off-UI-thread vocabulary reads. A provider denial does not delete the original word. [AOSP row-update reference](https://android.googlesource.com/platform/packages/providers/UserDictionaryProvider/%2B/refs/heads/android13-mainline-media-release/src/com/android/providers/userdictionary/UserDictionaryProvider.java).
- Verified exact local focused Gradle XML: 135 tests passed, zero skipped or failed, including four personal dictionary fixtures (synthetic provider add/edit/delete and rejected edit). No APK assembled and no real user dictionary touched. The broader local console again showed a background uncaught-handler message without a stack; confirm independent CI and do not treat JVM evidence as a physical editor/device test.
- Four bounded external HEAD samples returned HTTP 200: the two HeliBoard layout documentation links and representative Arabic/Turkish Codeberg dictionaries. This is not an exhaustive run of the external link suite.
- Next: reconcile the new exact CI, then verify remaining voice/runtime and F1 source acceptance. Personal-dictionary support on OEM devices, live corpus quality, and real-device microphone timing remain unverified. Do not start an intermediate APK merely to mark a phase complete.

## F1 scheduled continuation — speech/editor regression coverage

- Starting checkpoint `d6e0118d7f3923b24b5be153dd2895513cb8e165`: [GitHub run 48667088728](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48667088728) concluded successfully. Its independent XML artifact, 16466310825, shows 135 tests passed, zero failed or skipped; the GitHub job log does not show the local background-worker warning.
- Added four Robolectric editor fixtures using the Android speech recognizer shadow. They exercise replacement of partial text and exactly-once completion, manual typing with safe re-anchoring and rejection of the old recognizer's callback, keyguard blocking of late results, and a simulated screen-off receiver stopping a pending retry. These are simulated callbacks and editor operations; they do not exercise a microphone or a live speech provider.
- Exact local targeted XML: **139 passed, zero failed or skipped** (75 InputLogic, 7 voice/text, 18 StringUtils, 30 suggestions, 4 personal dictionary, 3 toolbar, 2 link/catalog). The known local background-worker warning appeared without a stack; the Gradle run succeeded. Check the exact independent runner before treating this as broader acceptance.
- The canonical registry assigns 72 requirements to F1. The focused checks do not clear that gate. Optional dictation-specific start/stop vibration and sound are still missing (VOICE-012/013), and NATIQ personal vocabulary still uses Android's UserDictionary provider; there is no evidence of application-layer encryption for SEC-002. Real-device microphone behavior and timings, broader vocabulary quality, and production acceptance remain pending. No APK was assembled.
- Next F1 source task: add opt-in voice start/stop feedback, off by default and silent during automatic reconnects, with focused tests. Keep SEC-002 open pending a data-preserving encrypted-store design and migration validation.

## F1 dictation controls and F2 readiness

- Added separate opt-in dictation vibration and sound settings in Preview, both disabled by default, with Arabic and English labels. Feedback is emitted once at the provider's readiness and on explicit Stop, not on automatic reconnects or forced privacy shutdown. The keyboard respects Android's haptic and sound settings, silent mode, and Do Not Disturb. Actual vibration, acoustic behavior and timing still require a physical device.
- Local focused JVM evidence: **141 passed, 0 failed, 0 skipped**. New fixtures verify disabled defaults, independent opt-ins, one readiness signal, quiet reconnects, and an explicit Stop signal. The known no-stack background worker warning appeared in the successful local run; independent CI and actual device output remain separate. No APK was assembled.
- Preflighted F2 without changing production F2 code: 53 requirements (21 clipboard, 15 UI, 8 security, 8 translation, 1 performance). Existing clipboard history, cursor-swipe and delete-swipe code should be reused; dedicated computer/programming/math pages were not found in the current layout assets. This is a source inventory, not acceptance.
- Translation remains blocked pending one authorized, compliant zero-cost service. [Hosted LibreTranslate](https://docs.libretranslate.com/guides/faq/) requires a purchased production key; [Apertium's published pairs](https://apertium.org/apy/listPairs) do not expose Arabic–English. Two [public LibreTranslate mirrors](https://docs.libretranslate.com/community/mirrors/) returned HTTP 503 and 403 from this environment's metadata probes respectively; neither was established as a production service for NATIQ. No user text was transmitted and no vendor was selected.
- Next: close the remaining F1 engineering gate, including evidence for personal-dictionary encryption and migration, before promoting F2. Continue independent clipboard/layout work once eligible even if the translation dependency remains blocked. Maintain the consolidated F4 APK strategy.

## F2 direct start — clipboard safety

- The owner directed F2 implementation to start while missing F1 acceptance evidence remains explicit. Neither phase is marked accepted, and the release is not promoted.
- CLIP-002: Preview history no longer expires by age, even when an older Preview preference selected a time limit. Turning capture off no longer deletes saved rows in Preview. The incompatible time-limit setting is removed for Preview; limits related to file size and actual available storage are separate.
- CLIP-018: bulk deletion removes only unpinned items, refreshes the list coherently, and in Preview leaves the Android system clipboard alone. Swipe uses the bound entry, rechecks its pinned state at deletion, and notifies the list once. Stale entries cannot delete a replacement even when SQLite reuses a row ID.
- CLIP-023: Preview automatic capture and suggestions reject missing editor, incognito, no-learning and password/PIN contexts, including fresh editor metadata. Sensitive-marked clips get neither history entries nor automatic suggestions. Preview does not repopulate history by reading a stale system clip on IME startup. Explicit paste is unchanged.
- Local focused JVM XML: **144 passed, 0 failed, 0 skipped**, including three clipboard tests for aged entries with an actual legacy one-minute setting, pinned/stale rows with recycled SQLite IDs, and protected editor metadata. Prior independent [CI 48668977018](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48668977018) yielded 141 passed. No APK assembled or device UI acceptance claimed.
- Still open: encrypted clipboard migration and lock, search/edit/folders and other advanced history controls, independent layouts, compliant Arabic–English translation provider, and on-device acceptance. No intermediate APK is intended. Keep the earlier F1 encryption gate active as well.

## F2 scheduled continuation — independent keyboard pages

- Previous [clipboard CI 48671777356](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48671777356) completed successfully; independently read XML artifact 16468140833: 144 passed, zero errors, failures or skips.
- UI-019/020/037/038 implementation: Preview now offers a mode selector on the typing and symbols layouts and three independent, bundled computer/programming/math keyboard pages. Switching uses the existing keyboard state machine and active subtype instead of replacing the editor or changing its language. Each page includes a return key and the selector.
- Computer page uses existing Android navigation, edit and shortcut dispatch, with a forward-delete key mapping and one-shot shortcut Shift. Programming and math use literal entry rather than correction or automatic punctuation/spaces. Actual input support still depends on the host editor.
- Tests cover table-driven page key inventories, Preview selector visibility in Arabic and English, explicit state transitions without a duplicate toggle, and literal insertion at an existing editor cursor. On-device mode-menu touch behavior and host-specific shortcuts still require acceptance evidence. No APK assembled and no gate marked accepted.
- Exact focused local JVM XML: **147 passed, 0 failed, 0 errors, 0 skipped**. The inherited, stackless local DefaultDispatcher warning appeared; Gradle returned success. Independent GitHub validation is separate.
- Next independent F2 task: clipboard search/edit/folder UI and scoped migration for encrypted storage/lock. Continue writing tools and validate host behavior. Translation provider and F1 personal-vocabulary encryption acceptance remain open.

## F2 scheduled continuation — saved clipboard text search and editing

- Prior [layouts CI 48673109866](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48673109866) succeeded; exact CI XML artifact 16468381726 contains 147 passes, zero failures, errors or skips.
- CLIP-004/005 implementation: Preview Settings → Preferences → Clipboard history → Manage saved clipboard text. Search matches Arabic and English substrings and canonically equivalent Unicode without changing saved text. Only text clips are exposed for editing; files continue through the existing clipboard panel.
- Search runs off the UI thread on an independent snapshot. Edits target the selected live row and original text, preserve its pin/timestamp, reject stale or duplicate edits, and commit to SQLite before refreshing the clipboard list. Tests use synthetic mixed Arabic/English text and a full 100,000-character payload. No text is sent to any service.
- The settings dialog requests Android screenshot protection and no personalized learning, and does not preserve the draft in saved UI state. This is not clipboard encryption, biometric lock, UI/device acceptance, or provider acceptance. No APK assembled.
- Local focused JVM XML: **149 passed, 0 failed, 0 skipped**, including the two new clipboard fixtures. This is not a physical-device clipboard UI test.
- Next independent work: persistent clipboard folders with a non-destructive SQLite migration and assignment/filter UI, then clipboard protection. Keep F1 personal-vocabulary encryption and F2 authorized-provider proof outstanding; do not mark a release gate as accepted.

## F2 direct continuation — persistent clipboard folders

- Prior [clipboard search/edit CI 48677519910](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48677519910) succeeded; independent XML artifact 16471011351 showed 149 passes with zero errors, failures or skips.
- CLIP-006 implementation: Preview Settings → Preferences → Clipboard history → Manage saved clipboard text can create and filter persistent folders, then assign or remove a folder when editing a clip. Saving the text and folder together is one database update; the pin, original timestamp and the rest of the history are unchanged. Case/canonical-equivalent names reuse the existing folder instead of creating a duplicate.
- SQLite v3→v4 creates the folder catalog and adds a nullable relation without deleting or rebuilding existing clips. Existing text/media metadata and pin flags remain intact. Legacy backups load without folders; new database backups restore folder names, membership and empty folders, remapped to local IDs.
- Synthetic SQLite fixtures cover v3 migration, persistence across reopening, combined editing/assignment and filter, and backup folder ID remapping while retaining the pin. No physical-device acceptance, no encrypted vault or clipboard lock claim, no APK.
- Exact local targeted JVM XML: **152 passed, 0 failed, 0 errors, 0 skipped**. GitHub CI and testing on a physical phone are independent.
- Next: implement the clipboard protection path (authenticated locking, Android Keystore-backed encrypted storage with migration and no silent data loss), then remaining writing tools and compliant translation provider. F1 personal-dictionary encryption acceptance remains open. Do not mark either phase accepted.

## F2 scheduled continuation — clipboard access lock

- Incoming [folders CI 48679044154](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48679044154) succeeded; independent artifact 16471867159 contains 152 passes, zero failures, errors or skips.
- CLIP-017/SEC-005 source implementation: opt-in from Preview Settings → Preferences → Clipboard history. NATIQ requests confirmation through the [Android screen-lock API](https://developer.android.com/reference/android/app/KeyguardManager), not an app-stored PIN. Enabling and disabling require confirmation; cancel, absent device credentials, unsupported OS, screen-off, process death, and an elapsed 60-second access window do not grant a bypass.
- Settings history/edit/search, keyboard history, clipboard suggestion and saved file access from newly opened history URIs are gated. The active keyboard history closes on relock. No payload is transferred to a provider. Explicit Android-system text paste remains distinct from NATIQ's saved history.
- As an interim measure, manual plaintext backup and restore are blocked while lock is enabled, and Preview [Android Auto Backup/device transfer rules](https://developer.android.com/identity/data/autobackup) exclude the clipboard database, journal files and clipboard media. These rules do not delete prior exports. Turning off the lock requires the same Android credential.
- Exact local focused XML: **154 passed, 0 failed or skipped**, including fail-closed credential/timing predicates and a simulated screen-off, with the Activity verified non-exported in the Preview manifest. The inherited stackless local `DefaultDispatcher` warning recurred without failing tests; independent CI remains separate.
- This is access control, not at-rest encryption. It does not revoke contents already pasted or read by another app, and real Android credential behavior still needs device acceptance. No APK assembled; no F1/F2 gate accepted. Next: guarded Android Keystore storage and a verified, non-destructive encrypted migration; preserve compatible backup paths, then remaining writing tools and compliant provider.

## Historical checkpoint (retained for traceability)

# NATIQ — current execution checkpoint

Updated: 2026-12-10. Policy: NATIQ SIMPLE FIRST. Target V1.0.0.

- P00-T001: remote source transfer VERIFIED at the start of this documentation task. main = 5bf4ce85fee82bde4e9216660879c50119f56404; source tree = 98f5a0f80531be46a6c93e848899323c7ca21f6d; reference tag natiq-upstream-heliboard-v4.2 = 0c60dffb03a4e2e7a37cb82210f5299f93c03979. Preserve this commit as the source baseline; subsequent documentation commits are expected.
- P00-T002: FAIL (baseline build run [48601195197](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48601195197) completed with failure). Root cause has not been investigated in this documentation task; retrieve job steps/logs first. Do not assume a code defect. No successful APK or tests verified here.
- P00-T003: PENDING; device/emulator baseline and artifact checks after successful CI.
- P01–P07: not accepted. Do not begin feature changes before P00 gate.
- Approved engineering references: [V1.0 index](natiq/v1.0/README.md); 252 requirements, 26 tasks, 8 phases.
- Next action: inspect failed baseline CI job logs and resolve only the necessary blocker using pinned versions. Run the appropriate baseline workflow; capture test evidence and APK. Keep original Android app code unchanged except for justified minimal build fixes.
- Documentation publication is not evidence of software acceptance. No build or source modifications made by this documentation task.

## Earlier preparation
The original preparation checkpoint recorded verified HeliBoard v4.2 sources, pinned whisper.cpp/GGML sources, model verification scripts and a local Gradle network failure. That historic state is superseded by the remote refs and CI result above.
