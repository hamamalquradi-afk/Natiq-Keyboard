#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
out="$1"
jni="$root/app/src/main/jni"
java_home="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
export JNI_DIR="$jni" JAVA_INCLUDE="$java_home/include" INSPECT_DIR="$(dirname "$0")" OBJECT_DIR="$tmp"
# Use the shipping source set, not a separate dictionary parser.
{ printf 'include %s/NativeFileList.mk\n' "$jni"; printf 'list:\n\t@echo $(LATIN_IME_CORE_SRC_FILES)\n'; } |
  make -sf - list | tr ' ' '\n' | sed '/^$/d' |
  xargs -P "${NATIQ_HOST_JOBS:-4}" -I{} bash -c 'f="$1"; g++ -std=c++17 -O1 -DHOST_TOOL -I"$JNI_DIR/src" -I"$JAVA_INCLUDE" -I"$JAVA_INCLUDE/linux" -c "$JNI_DIR/src/$f" -o "$OBJECT_DIR/${f//\//_}.o"' _ '{}'
g++ -std=c++17 -O1 -DHOST_TOOL -I"$jni/src" -I"$java_home/include" -I"$java_home/include/linux" "$root/tools/natiq-preview-dictionaries/inspect.cpp" "$tmp"/*.o -o "$out"
