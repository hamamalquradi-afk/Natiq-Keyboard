#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
apk=app/build/outputs/apk/release/NATIQ-V1.0.3-unsigned.apk
audit="${1:?dictionary-audit.json required}"
out="${2:?evidence directory required}"
test -s "$apk"
mkdir -p "$out"
tools="$ANDROID_HOME/build-tools/36.0.0"
"$tools/aapt2" dump badging "$apk" > "$out/badging.txt"
grep -F "package: name='com.natiq.keyboard' versionCode='4207' versionName='1.0.3'" "$out/badging.txt"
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
    from hashlib import sha256
    def plate(name):
        data=z.read('assets/plates/'+name)
        assert data==pathlib.Path('app/src/preview/assets/plates',name).read_bytes()
        return data
    hashes=set()
    index=plate('index').decode().splitlines()
    assert index[0]=='2|1|4206' and len(index)==13
    for page in index[1:]:
        name,count,digest=page.split('|')
        data=plate(name+'.tsv')
        assert sha256(data).hexdigest()==digest and len(data.splitlines())==int(count)
        for line in data.decode().splitlines():
            f=line.split('|')
            assert len(f)==27 and f[7] not in frames and f[7] not in hashes
            hashes.add(f[7])
            thumb=plate(f[0]+'.webp')
            art=pathlib.Path('themes/v2',f[0]+'.webp').read_bytes()
            assert sha256(art).hexdigest()==f[7] and len(art)==int(f[6])
            assert sha256(thumb).hexdigest()==f[15] and len(thumb)==int(f[14])
    assert len(hashes)==500
    assert all('lib/'+abi+'/libnatiq_mt.so' in z.namelist() for abi in ('arm64-v8a','x86_64'))
    assert not any('local-test/' in p or 'intgemm.alphas.bin' in p for p in z.namelist())
    assert z.testzip() is None
    assert all('lib/'+abi+'/libjni_latinime.so' in z.namelist() for abi in ['x86','x86_64','armeabi-v7a','arm64-v8a'])
    assert not any('whisper' in p.lower() or 'ggml' in p.lower() or p.endswith('.gguf') for p in z.namelist())
PY
sha256sum "$apk" > "$out/SHA256SUMS"
stat -c %s "$apk" > "$out/size.txt"
git rev-parse HEAD > "$out/source.txt"
cp "$audit" "$out/"
