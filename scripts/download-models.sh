#!/usr/bin/env bash
set -euo pipefail
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
exec python3 - "$root/models/manifest.json" "${1:-small}" "${2:-$root/models}" <<'PY'
import hashlib, json, os, pathlib, sys, tempfile, urllib.request
manifest, alias, destination = sys.argv[1:]
models=json.loads(pathlib.Path(manifest).read_text())["models"]
if alias not in models:
    sys.exit("Unknown model: " + alias + "; choose " + ", ".join(models))
m=models[alias]
dest=pathlib.Path(destination)
dest.mkdir(parents=True,exist_ok=True)
target=dest/m["file"]
def valid(path):
    if not path.is_file() or path.stat().st_size!=m["size_bytes"]:
        return False
    with path.open("rb") as stream:
        return hashlib.file_digest(stream,"sha256").hexdigest()==m["sha256"]
if valid(target):
    print(f"Verified cached model: {target}")
    sys.exit(0)
fd,tmp=tempfile.mkstemp(dir=dest,prefix=target.name+".",suffix=".part")
tmp=pathlib.Path(tmp)
try:
    received=0
    with os.fdopen(fd,"wb") as out, urllib.request.urlopen(m["url"],timeout=60) as source:
        while chunk:=source.read(1024*1024):
            received+=len(chunk)
            if received>m["size_bytes"]:
                sys.exit("Unexpected model size")
            out.write(chunk)
    if not valid(tmp):
        sys.exit("Model rejected: size or SHA-256 does not match")
    tmp.replace(target)
    print(f"Downloaded and verified: {target}")
finally:
    tmp.unlink(missing_ok=True)
PY
