# NATIQ — current execution checkpoint

Updated: 2026-12-10. Policy: NATIQ SIMPLE FIRST. Target V1.0.0.

- P00-T001: remote source transfer VERIFIED at the start of this documentation task. main = 5bf4ce85fee82bde4e9216660879c50119f56404; source tree = 98f5a0f80531be46a6c93e848899323c7ca21f6d; reference tag natiq-upstream-heliboard-v4.2 = 0c60dffb03a4e2e7a37cb82210f5299f93c03979. Preserve this commit as the source baseline; subsequent documentation commits are expected.
- P00-T002: FAIL (baseline build run [48601195197](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48601195197) completed with failure). [Job 149347864248](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48601195197/job/149347864248) confirms `sdkmanager: command not found` (exit 127) before Gradle compilation. No successful APK or tests verified.
- P00-T003: PENDING; device/emulator baseline and artifact checks after successful CI.
- P01–P07: not accepted. Do not begin feature changes before P00 gate.
- Approved engineering references: [V1.0 index](natiq/v1.0/README.md); 252 requirements, 26 tasks, 8 phases.
- NATIQ-P00-BUILD-RECOVERY-001: bootstrap Android Command-line Tools in CI, explicitly verify platform 37 and NDK 28.0.13004108, retain original app code and Gradle dependencies, and record APK signature/hash evidence. [Recovery run 48607802821](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48607802821) initialized `sdkmanager` successfully, then exposed that Google's package name for platform 37 is `platforms;android-37.0`. The CI package identifier/path is corrected; compile SDK and dependencies are unchanged. [Run 48608132860](https://github.com/hamamalquradi-afk/Natiq-Keyboard/actions/runs/48608132860) verified SDK 37.0 and NDK, then failed in debug unit tests: 15 reported executions, 9 class initialization failures. The inherited `robolectric.properties` has `sdk=36`; Robolectric 4.16.1 requires Java 21 for SDK 36, while the workflow was using Java 17. Assembly remains on Java 17; the original debug unit suite now runs on Java 21, with no changed tests or dependencies. Retest pending; neither P00-T002 nor P00-T003 is accepted.
- Documentation publication is not evidence of software acceptance. No build or source modifications made by this documentation task.

## Earlier preparation
The original preparation checkpoint recorded verified HeliBoard v4.2 sources, pinned whisper.cpp/GGML sources, model verification scripts and a local Gradle network failure. That historic state is superseded by the remote refs and CI result above.
