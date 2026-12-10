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
