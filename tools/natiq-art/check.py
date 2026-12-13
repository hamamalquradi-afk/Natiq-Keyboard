# SPDX-License-Identifier: GPL-3.0-only
from pathlib import Path
from hashlib import sha256
from collections import Counter
from PIL import Image

rows = Path('app/src/preview/assets/natiq-gallery.tsv').read_text().splitlines()
images = set()
motion = Counter()
groups = Counter()
shapes = set()
for line in rows:
    key, group, arabic, title, label, effect, size, digest, *colors = line.split('|')
    f = Path('themes/v1')/(key+'.webp')
    assert f.stat().st_size == int(size) and sha256(f.read_bytes()).hexdigest() == digest
    with Image.open(f) as image:
        assert image.size == (800,400)
        images.add(sha256(image.tobytes()).digest())
        shapes.add(image.convert('L').resize((32,16)).tobytes())
    assert 0 <= int(effect) <= 5 and len(colors) == 4
    motion[group] += int(effect)>0
    groups[group] += 1
assert len(rows)==len(images)==len(shapes)==len(list(Path('themes/v1').glob('*.webp')))==488
assert len(groups)==30 and set(motion.values())=={5}
print(len(images),'distinct decoded images,',sum(motion.values()),'motion profiles,',len(groups),'collections')
