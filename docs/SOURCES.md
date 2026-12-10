# Pinned sources

| Role | Upstream | Revision | How to obtain |
|---|---|---|---|
| Android base | [HeliBoard](https://github.com/HeliBorg/HeliBoard) | v4.2, `0c60dffb03a4e2e7a37cb82210f5299f93c03979` | Root, original Git ancestry; local tag `natiq-upstream-heliboard-v4.2` |
| Local inference | [whisper.cpp](https://github.com/ggml-org/whisper.cpp) | v1.9.6, `96ec4d9823e9d0211944172da35f9f29134af990` | Full pinned source and GGML under `third_party/whisper.cpp` |
| Algorithm reference | [OpenAI Whisper](https://github.com/openai/whisper/tree/31243bad24cc746f07d4c8bfdd2d974872cb1803) | v20250625, `31243bad24cc746f07d4c8bfdd2d974872cb1803` | Pinned remote, no PyTorch in Android |
| Voice-engine reference | [Marmalade STT](https://github.com/maxwhipw/marmalade-stt-android/tree/c51648c0fe7cca8f92a7300809efd1c0a51261ce) | `c51648c0fe7cca8f92a7300809efd1c0a51261ce` | Pinned remote, not vendored |
| Integration reference | [WhisperBoard](https://github.com/david-digitis/WhisperBoard/tree/dc2d78558179015371eb9bb7a48e3ef1185088e4) | `dc2d78558179015371eb9bb7a48e3ef1185088e4` | Pinned remote, not vendored |

HeliBoard upstream tree: `3da07cb5620c8f048c2c66c3b80a6c7d4183d720`, 2,198 tracked paths. No code from Hamam Keyboard was used. Vendor origin and revision are immutable; do not regenerate from a floating branch.

Official whisper.cpp Android example JNI/CMake is under `examples/whisper.android/lib/src/main/jni/whisper/` in the vendor tree; the parallel Java sample is also included. Its example pins NDK 25.2.9519653. NATIQ must independently test the engine against the baseline app's pinned NDK 28.0.13004108 before integrating. No JNI bindings are wired to the app in this checkpoint.

## Reference review

- Marmalade STT: `AndroidMicCapture.kt` is the microphone boundary; `StreamingSession.kt` and `NearSilence.kt` are useful references for pauses and resumption; `ModelInstaller.kt` hashes downloaded files before accepting them. Its README documents HeliBoard interoperability through a separate voice IME and lists Arabic-capable engines. That is reference behavior, not a NATIQ performance or language-accuracy claim.
- WhisperBoard: `latin/whisper/AudioRecorder.kt` uses Android AudioRecord; `WhisperManager.kt` coordinates local recognition; `LatinIME.java` contains editor insertion via `commitText`. Review just those portions and their dependencies before any reuse; do not copy cloud, analytics, or unrelated integration code.
- Baseline has the original Arabic layouts and all packaged dictionaries. A standalone `main_ar.dict` is not present in this tag; no new dictionary was imported as part of initialization.
