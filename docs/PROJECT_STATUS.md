# NATIQ-INIT-001

- PASS: verified HeliBoard v4.2 SHA, tree and 2,198 tracked files; upstream ancestry retained.
- PASS: acquired pinned whisper.cpp source, including GGML and the upstream Android JNI/CMake examples.
- PASS: pinned all reference revisions and prepared model integrity verification.
- BLOCKED locally: Gradle Wrapper could not fetch 9.7.1 (Network is unreachable from Java); Android build and tests did not start.
- NOT EXECUTED at preparation time: GitHub push, Actions, Android install or voice recognition.
- Next: publish the prepared tree to the authorized independent repository, verify exact SHA/tag, run baseline Actions, then tackle NATIQ identity and a bounded offline Android ARM64 voice probe. Do not change upstream app identity before obtaining baseline evidence.
