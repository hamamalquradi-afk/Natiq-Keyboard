# SPDX-License-Identifier: GPL-3.0-only
"""Downsample existing GPL artwork once. Normal verification is read-only."""
from pathlib import Path
from hashlib import sha256
from io import BytesIO
import sys
from PIL import Image

assets = Path("app/src/preview/assets")
dest = assets/"natiq-frames"
write = sys.argv[1:] == ["--derive"]
if write:
    dest.mkdir(exist_ok=True)
seen = set()
for line in (assets/"natiq-gallery.tsv").read_text().splitlines():
    key, *_, digest, bg, surface, function, accent = line.split("|")
    source = Path("themes/v1")/(key+".webp")
    assert sha256(source.read_bytes()).hexdigest() == digest
    out = dest/(digest+".webp")
    with Image.open(source) as image:
        buffer = BytesIO()
        image.resize((160,80),Image.Resampling.LANCZOS).save(buffer,"WEBP",quality=65)
        if write:
            out.write_bytes(buffer.getvalue())
        assert out.read_bytes() == buffer.getvalue()
    with Image.open(out) as frame:
        assert frame.size == (160,80)
        seen.add(sha256(frame.tobytes()).digest())
assert len(seen) == len(list(dest.glob("*.webp"))) == 488
print(len(seen), "unique previews", sum(p.stat().st_size for p in dest.glob("*.webp")), "bytes")
