# Baseline build

Unchanged upstream toolchain: JDK 17 per upstream Actions, Gradle 9.7.1 via its checked wrapper, Android API 37, NDK 28.0.13004108. The Android app SDK and dependencies are not downgraded or patched to make this check green.

Run `./gradlew --no-daemon :app:assembleDebug :app:testDebugUnitTest` with the toolchain installed. These are the normal debug tasks, not the upstream `runTests` configuration with known exclusions. Read the actual JUnit reports; a build by itself does not establish runtime acceptance. No instrumented Android tests are run by this job. APKs and JUnit are archived, never published as stable.

GitHub: **Actions → NATIQ upstream baseline → Run workflow**, or push the initial setup commit to main. The CI asserts that the Android source tree, wrapper, and Gradle settings equal the upstream baseline before building. Do not run this unchanged-baseline guard over future implementation changes without revising its intended scope.

Before Preview or Release run `bash tools/natiq-translation/build.sh` with ANDROID_HOME and CMake on Linux x86_64. For Android tests only also run `python3 tools/natiq-translation/fixtures.py`. The model files must stay outside the application package. See [translation evidence](TRANSLATION.md).
