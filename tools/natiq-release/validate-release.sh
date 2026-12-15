#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
apk=app/build/outputs/apk/release/NATIQ-V1.0.2-unsigned.apk
audit="${1:?dictionary-audit.json required}"
out="${2:?evidence directory required}"
test -s "$apk"
mkdir -p "$out"
tools="$ANDROID_HOME/build-tools/36.0.0"
"$tools/aapt2" dump badging "$apk" > "$out/badging.txt"
grep -F "package: name='com.natiq.keyboard' versionCode='4206' versionName='1.0.2'" "$out/badging.txt"
if grep -q '^application-debuggable' "$out/badging.txt"; then exit 1; fi
grep -F "android.permission.RECORD_AUDIO" "$out/badging.txt"
"$tools/zipalign" -c -P 16 4 "$apk"
python3 tools/natiq-preview-dictionaries/verify-apk.py "$apk" "$audit"
python3 - "$apk" <<'PY'
import sys,zipfile,pathlib
with zipfile.ZipFile(sys.argv[1]) as z:
    assert z.read('assets/natiq-gallery.tsv')==pathlib.Path('app/src/preview/assets/natiq-gallery.tsv').read_bytes()
    frames = {line.split('|')[7] for line in z.read('assets/natiq-gallery.tsv').decode().splitlines()}
    assert len(frames) == 488
    for digest in frames:
        name = 'assets/natiq-frames/' + digest + '.webp'
        assert z.read(name) == pathlib.Path('app/src/preview', name).read_bytes()
    assert z.testzip() is None
    assert all('lib/'+abi+'/libjni_latinime.so' in z.namelist() for abi in ['x86','x86_64','armeabi-v7a','arm64-v8a'])
    assert not any('whisper' in p.lower() or 'ggml' in p.lower() or p.endswith('.gguf') for p in z.namelist())
PY
sha256sum "$apk" > "$out/SHA256SUMS"
stat -c %s "$apk" > "$out/size.txt"
git rev-parse HEAD > "$out/source.txt"
cp "$audit" "$out/"
