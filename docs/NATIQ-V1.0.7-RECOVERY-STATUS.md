# NATIQ-RECOVERY-017
Integration only. Start and current implementation base 8629927fbf8d1ffbebe436f6cb7f333c19010f87. Preserved snapshot workflow and 1.0.6 history. Clean starting tree. No release run yet.
First checks cover signer, native compatibility and arithmetic. Pending input, data, UI, lifecycle, regression evidence and release. Device acceptance and signing are owner-local.

## Local checkpoint
- Native host C++17 and UBSan passed 66 tests in 21 suites. FormatUtils explicitly rejects 2 and 201. Check 202 separately and use unsigned masks at bit 31. Termux tests passed ten cases including owner V3.0 and public-key rejection.
- First local Robolectric run ran out of /tmp space. Test scratch moved to tmpfs. The next pass ran 312 tests. Four XLink tests missed the network proxy. A custom currency mapping was collapsed by code-only uniqueness. Preserve custom non-letter mappings. Restrict inserted-output comparison to letters. Next check full XML with configured JVM proxy.
- Clipboard database initialization and 10-second cooldown used to look empty. History now retries, respects the privacy lock and invalidates pending copy callbacks. Bulk restore skips repeated UI refreshes and sorting until transaction completion. Large history test checks 10,001 encrypted rows, failed merge, repeat and reopen. Restore stages encrypted input in private no-backup storage for authenticated replay. No new schema. Multi-provider rollback is not atomic.
- Keyboard and input changes cover numeric preferences, script-specific popups, symbol snippets, swipe down, word selection, borderless keys, voice callbacks, local phrase preferences, conditional candidates and draft-only prediction. Explicit MT live insertion opt-in excluded from backup. The original model digests remain pinned. Test actual live network, ZIP and separate editor in CI.
- Pending release workflow IDs, Android checks, Lint and final evidence. Do not infer hardware acceptance from emulator results. No signing credentials in the workspace.

## Integration review

Branch `integration/natiq-v1.0-simple-first`. Resolve the current candidate with `git rev-parse HEAD` and the matching workflow IDs with `gh run list --commit "$(git rev-parse HEAD)"`. No CI attempts before this checkpoint.

| Area | Change and cause | Remaining acceptance |
|---|---|---|
| Input | Broaden sparse phrase matches with local frequency data. Limit ambiguous one-word prepositions. Use learned multi-token history only under learning controls. [Measurements](../tools/natiq-evaluation/README.md) cover 800 contexts. | First-choice Yemeni accuracy still low. Check device typing and restart. |
| Keyboard | Remove unrelated popup fallbacks, retain custom currency keys, support keypad-specific digits and reposition the layout selector. Offer toolbar symbol access and word controls. Filter short, slow and sideways movement. | Check physical touch, voice interruptions, gesture conflicts and alternate layouts. |
| Clipboard | Distinguish transient initialization from an empty database. Batch merge refresh. Exercise 100 session changes on API 31. | Verify on-device encrypted history across update, lock, process death and rotation. |
| Translation | Hidden host suggestions could not edit drafts. Bind a dedicated candidate row and isolate the host unless live insertion is enabled. | Verify downloaded and imported models and both directions. |
| UI | Avoid drawing native key plates over borderless designs. Keep gallery assets unchanged. | Inspect emulator evidence and compare actual key styles on the owner device. |
| Archive | Stage authenticated ciphertext for replay. No schema replacement. | Cross-provider writes cannot be one database transaction. Verify owner archives and mixed media under memory pressure. |
| Native and signing | Avoid signed high-bit shift. Separate supported format from rejected legacy formats. Accept V3.0 signer label and reject public-key hashes. | Verify production certificate locally and upgrade in place. |

Local full JVM round reached 311/312. Codeberg returned HTTP 504 to HEAD for emoji_mni.dict. No exception added to the test. Next run the targeted checks and use the same SHA for Android and release validation.

## Batch paths
- .github/workflows/natiq-integration-checks.yml
- app/build.gradle.kts
- app/src/androidTest/java/helium314/keyboard/latin/NatiqClipboardImeTest.kt
- app/src/main/assets/natiq-tatoeba.txt
- app/src/main/java/helium314/keyboard/keyboard/Key.java
- app/src/main/java/helium314/keyboard/keyboard/KeyboardActionListener.java
- app/src/main/java/helium314/keyboard/keyboard/KeyboardActionListenerImpl.kt
- app/src/main/java/helium314/keyboard/keyboard/KeyboardView.java
- app/src/main/java/helium314/keyboard/keyboard/MainKeyboardView.java
- app/src/main/java/helium314/keyboard/keyboard/clipboard/ClipboardHistoryView.kt
- app/src/main/java/helium314/keyboard/keyboard/internal/keyboard_parser/KeyboardParser.kt
- app/src/main/java/helium314/keyboard/keyboard/internal/keyboard_parser/floris/NatiqAlternatives.kt
- app/src/main/java/helium314/keyboard/latin/ArabicRelations.kt
- app/src/main/java/helium314/keyboard/latin/ClipboardHistoryManager.kt
- app/src/main/java/helium314/keyboard/latin/ContextBank.kt
- app/src/main/java/helium314/keyboard/latin/LatinIME.java
- app/src/main/java/helium314/keyboard/latin/NatiqContinuations.kt
- app/src/main/java/helium314/keyboard/latin/NatiqVoice.kt
- app/src/main/java/helium314/keyboard/latin/QuickText.kt
- app/src/main/java/helium314/keyboard/latin/SymbolShelf.kt
- app/src/main/java/helium314/keyboard/latin/TranslationModels.kt
- app/src/main/java/helium314/keyboard/latin/TranslationPanel.kt
- app/src/main/java/helium314/keyboard/latin/database/ClipboardDao.kt
- app/src/main/java/helium314/keyboard/latin/settings/Defaults.kt
- app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripView.kt
- app/src/main/java/helium314/keyboard/latin/utils/PopupKeysUtils.kt
- app/src/main/java/helium314/keyboard/settings/NatiqHub.kt
- app/src/main/java/helium314/keyboard/settings/preferences/NatiqArchive.kt
- app/src/main/java/helium314/keyboard/settings/screens/NatiqGallery.kt
- app/src/main/java/helium314/keyboard/settings/screens/PreferencesScreen.kt
- app/src/main/java/helium314/keyboard/settings/screens/QuickPreference.kt
- app/src/main/java/helium314/keyboard/settings/screens/ToolbarScreen.kt
- app/src/main/jni/src/dictionary/utils/trie_map.h
- app/src/main/jni/tests/dictionary/utils/format_utils_test.cpp
- app/src/main/res/values-ar/natiq107.xml
- app/src/main/res/values/natiq107.xml
- app/src/test/java/helium314/keyboard/KeyboardParserTest.kt
- app/src/test/java/helium314/keyboard/latin/NatiqClipboardTest.kt
- app/src/test/java/helium314/keyboard/latin/NatiqFieldTest.kt
- docs/NATIQ-V1.0.7-RECOVERY-STATUS.md
- docs/PROJECT_STATUS.md
- tools/natiq-evaluation/README.md
- tools/natiq-evaluation/probe.py
- tools/natiq-evaluation/relationships.py
- tools/natiq-evaluation/yemen.txt
- tools/natiq-release/README.md
- tools/natiq-release/sign.sh
- tools/natiq-release/termux.sh
- tools/natiq-release/test-termux.sh
- tools/natiq-release/validate-release.sh

## Reconnected workspace

Recovered 50 staged paths at 2403f5f907c75cc44ce5e4c93fac2d2c7058715b. Verified an incremental bundle and binary patch against 8629927. Completed symbol deduplication. The same Codeberg emoji_mni.dict HEAD returned 200. Retry only HTTP 502–504 on the exact dictionary URL up to twice, still require 200. 14 field tests plus knownDictionaries passed. Android test Kotlin compiled. Lint now reports 444 MissingTranslation errors outside Arabic/English and no other error categories. No lint suppression added.

Additional paths
- app/src/test/java/helium314/keyboard/XLinkTest.kt
- app/src/androidTest/java/helium314/keyboard/latin/NatiqUpgradeTest.kt
- .github/scripts/natiq-clipboard-android.sh
- .github/workflows/natiq-clipboard-android.yml

API 31 installs Preview from f2f6f92, seeds a pinned clip, folder, learned token preference, shortcut and language pair, then replaces it in place with the candidate Preview using the same ephemeral runner identity. This exercises a same-code Preview replacement, not owner Release signatures or every data type. Next retrieve the same-commit workflow records, inspect XML, device logs, screenshots and the APK before delivery.

## Corrective validation after 6c35e149c1d64d41654148dee9d5ce6fd05e64c4

- Runs 52170022560 and 52170022371. Verified XML 242/242 focused, 313/313 full. API 26 passed 53/53. API 31 passed 58/60 including both upgrade stages. API 35 passed 50/53. Optional credential passed on 26 and 31. API 35 could no longer locate the system PIN field before keystrokes. Keep authentication intact. Release correctly gated.
- API 35 NUMPAD was active, but the reported accessibility descendants still belonged to the alphabet. Explicitly refresh the automation cache after the switch, verify the actual page and Arabic subtype again. Clipboard timeouts showed the Preferences hierarchy, zero editable actions. Re-query the enabled row after scrolling and invoke its semantic click instead of relying on possibly clipped text coordinates. Keep all original search and persistence checks.
- The API 31 draft exposed a suggestion but did not confirm selection. Give the source a stable ID, support accessible caret changes, invalidate candidate clicks by source and caret instead of inference generation, and assert every prefix before selecting a freshly laid out candidate. Verify exact source and host separately.
- Expanded Preview upgrade across the existing 1.0.6 build and candidate using real encrypted media, screenshot flags, title, folder, favorite, model hashes, downloaded art, custom theme, toolbar, voice and retention. Check the Android user dictionary when its provider resolves. Remove synthetic records only after verification.
- Next verify corrective CI reports by head SHA. Do not issue a candidate if the Android gate fails. Signing and device acceptance remain separate.

## Follow-up for be053e31270f33362679ee45f92e057ad8dca59f

Runs 52305120528 / 52305120543. Focused 242/242, full 313/313. API 26 53/53, 31 58/60, 35 52/53. PIN passed 26 and 31 only. Translation draft and host isolation, Arabic numeral transitions and expanded in-place upgrade passed. On restart the settings label was found during scrolling but no enabled control was left in the settled tree (31/35). Reacquire the active window and actionable preference on each scroll, bringing clipped rows inside the viewport. The 31 stress run missed returning from the first history close. Activate the visible close button directly after toolbar scrolling and also verify the live keyboard state on each of 100 cycles. Keep separate physical touch tests. Record provider availability without dictionary contents. Next check all three evidence archives for the same commit.
