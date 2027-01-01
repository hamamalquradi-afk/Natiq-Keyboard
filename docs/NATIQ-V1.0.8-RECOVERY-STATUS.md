# NATIQ 1.0.8 · 4212 · R2 field recovery

Integration only on `integration/natiq-v1.0-simple-first`. Parent release 9156c4dcd789b853ab323327536c740cef4066b5. Never use Preview as the owner update. Production signing and in-place installation remain owner-only.

## Field baseline

The owner supplied ID groups for the 223 checks. This preserves the original observations. The remaining IDs are working by subtraction, including comments requiring review. None of these statuses is a new device result.

- FAILED 71 72 74 111 112 113 114 137 138 143 144 159 162 163 194 198
- PARTIAL 3 4 5 13 38 81 87 123 166 174 186 210 211 217 218 219 223
- Untested 6 21 104 105 106 125 126 127 128 129 139 142 192 200 201 202 203 204 205
- Review 11 43 56 64 91 118 120 169. Retain deletion checks 146–157.
- PENDING PHYSICAL VERIFICATION for IDs 1–223 on the installed update. No per-item test descriptions beyond the supplied contract were inferred.

## Trace by contract section

| Sections | Engineering status | Evidence and open checks |
|---|---|---|
| 01–03 | VERIFIED | Branch, clean 1.0.7 parent and archived baseline |
| 04–09 | IMPLEMENTED | ParserTest.r2EveryKeyAndShift emits TSV rows prefixed R2 in the JVM XML. These verify parser outputs. IME popup traces sample touch interaction. Exhaustive slide-to-commit, landscape, font and OEM coverage remain PARTIAL. |
| 10–12 | IMPLEMENTED | Six keys, tool shortcuts, language swipe with held vertical cursor, keypad and ordinary symbol pages. Explicit legacy cursor swipe remains selectable. Check diagonal movement, physical cursor column and accessibility. |
| 13 | PARTIAL | Local packs, draft suggestions, manual and live composition, separate status, clipboard selection. Test full sentences, long drafts, app and connection changes on Samsung. |
| 14 | VERIFIED | Frozen 800-context JVM probe below. Personal on-device learning and exact IME latency are outside this isolated measurement. |
| 15–17 | PARTIAL | Single-column list, category snapshots, access gating, image preview and delayed captures. Exercise authorized Samsung folder, permission recovery and WhatsApp draft without sending. |
| 18–20 | PARTIAL | Gesture arbitration, voice partial handling, nested Back and settings process lifetime. Physical provider silence, long speech, rapid settings changes and all editor combinations remain unverified. |
| 21–22 | PARTIAL | Existing artwork unchanged. Borderless handling extended to functional keys. Thermal, frame, battery and prolonged use need hardware. |
| 23–24 | IMPLEMENTED | Disposable Preview chain 1.0.6 → 1.0.7 → 1.0.8 with encrypted fixtures, plus archive tests. No production keystore in CI. |
| 25–30 | PENDING PHYSICAL VERIFICATION | Match both Actions runs by full SHA. Consult release report for artifact digest, API counts, lint, screenshot scope, optional credential and manual checks. |
| 31 | PENDING PHYSICAL VERIFICATION | Owner acceptance remains open. |

## Frozen prediction probe

Same 800 contexts and ordering as 1.0.7. Counts are top one, three, five then covered. MRR shown to six places. No duplicate rows. These are candidates before native and personal ranking.

| Group | 1.0.7 | 1.0.8 | MRR before → after |
|---|---|---|---|
| Arabic 300 | 5/9/11/138 | 5/9/11/138 | 0.025897 → 0.025895 |
| Yemeni 200 | 4/4/6/108 | 5/5/8/109 | 0.027415 → 0.031903 |
| English 200 | 5/7/9/83 | 5/7/9/83 | 0.032955 → 0.032955 |
| Mixed 100 | 2/2/2/37 | 2/2/2/37 | 0.021672 → 0.021672 |

The single extra Yemeni top choice is a small change. Standard Arabic lost some lower-rank precision. Median candidate latency in microseconds (Arabic, Yemeni, English, mixed) was 34.7/11.5/6.5/7.6 → 25.5/9.3/4.1/5.3. Approximate retained JVM heap was 2162408 → 2205584 bytes. One host run cannot establish device performance.
