#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
base="${RUNNER_TEMP:-$PWD/app/build}/natiq-translation"
src="$base/slimt"
mkdir -p "$base"
fetch() {
    local repo="$1" path="$2" pin="$3"
    if [[ ! -d "$path/.git" && ! -f "$path/.git" ]]; then
        git init -q "$path"
        git -C "$path" fetch -q --depth=1 "https://github.com/$repo.git" "$pin"
        git -C "$path" checkout -q --detach FETCH_HEAD
    fi
    test "$(git -C "$path" rev-parse HEAD)" = "$pin"
    git -C "$path" diff --quiet --ignore-submodules HEAD
}
fetch DavidVentura/slimt "$src" fdc0f98706b193bf17cb419f2fe08bf1d9913607
fetch browsermt/sentencepiece "$src/3rd-party/sentencepiece" 8cbdf13794284c30877936f91c6f31e2c1d5aef7
fetch google/ruy "$src/3rd-party/ruy" c04e5e52ae6b144f74ac032652e3c538bda15c9b
fetch pytorch/cpuinfo "$src/3rd-party/ruy/third_party/cpuinfo" 082deffc80ce517f81dc2f3aebe6ba671fcd09c9
ndk="$ANDROID_HOME/ndk/28.0.13004108"
for abi in x86_64 arm64-v8a; do
    cmake -S tools/natiq-translation/android -B "$base/$abi" \
        -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-26 -DCMAKE_BUILD_TYPE=Release \
        -DSLIMT="$src" -DCMAKE_POLICY_VERSION_MINIMUM=3.5
    cmake --build "$base/$abi" --target natiq_mt -j3
    out="app/src/preview/jniLibs/$abi/libnatiq_mt.so"
    mkdir -p "$(dirname "$out")"
    "$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" -o "$out" "$base/$abi/libnatiq_mt.so"
    readelf -lW "$out" | awk '$1=="LOAD"{n++; if ($NF!="0x4000")exit 1} END{if(!n)exit 1}'
done
