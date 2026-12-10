#!/usr/bin/env python3
"""Prepare Preview-only binary dictionaries from pinned, redistributable inputs."""
import collections
import hashlib
import json
import pathlib
import re
import shutil
import subprocess
import sys
import unicodedata as ud

root = pathlib.Path(__file__).resolve().parents[2]
work = pathlib.Path(sys.argv[1]).resolve()
out = root / "app/src/preview/assets/dicts"
base = root / "app/src/main/assets/dicts"
out.mkdir(parents=True, exist_ok=True)
audit = work / "dictionary-audit.json"
work.mkdir(parents=True, exist_ok=True)
rev = "ff0cd52be8d9530200fefe8b296c53d4f662091e"
origin = f"https://codeberg.org/Helium314/aosp-dictionaries/raw/commit/{rev}/"
downloads = {
    "dictionaries/main_ar__experimental.dict": "d4d88d10eb0d7023525f8bc7c24d5562ded72d0e75d4e3f8e8f0219f5dfc3a5f",
    "dictionaries/main_en_us__experimental.dict": "2726c2741ae6a52f8b12204c5d8d7e63bf5f6930cc794adb6c4f285e1fa912d0",
    "dictionaries/main_en_gb__experimental.dict": "17f8b5ff2227167d3a0a3cb436c8982b8957a94fe0e41bb11561c8cf4b51541f",
    "dicttool_aosp.jar": "a8c5bd21f631ed0a92235d42d2fe83af5d70216172bf7e22781a9a946858237e",
}

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

for relative, sha in downloads.items():
    path = work / pathlib.Path(relative).name
    if not path.exists():
        temporary = path.with_suffix(".partial")
        subprocess.run(["curl", "--fail", "--silent", "--show-error", "--location",
                        "--retry", "2", "--max-time", "70", origin + relative,
                        "-o", str(temporary)], check=True)
        if digest(temporary) != sha:
            raise ValueError(f"Checksum mismatch: {relative}")
        temporary.replace(path)
    if digest(path) != sha:
        raise ValueError(f"Checksum mismatch: {relative}")

inspect = work / "inspect"
if not inspect.exists():
    subprocess.run(["bash", str(root / "tools/natiq-preview-dictionaries/build-inspector.sh"),
                    str(inspect)], check=True)

def read(path, lang):
    result = {}
    count = 0
    with subprocess.Popen([str(inspect), str(path)], stdout=subprocess.PIPE,
                          text=True, encoding="utf-8", errors="strict") as process:
        for line in process.stdout:
            word, score, flagged = line.rstrip("\n").split("\t")
            count += 1
            word = ud.normalize("NFC", word)
            if flagged != "0" or not 2 <= len(word) <= 46:
                continue
            if lang == "ar":
                # Strip optional vowel marks and decorative elongation only.
                # Distinct Alef/Hamza, Maqsura/Ya and Marbuta/Haa spellings stay distinct.
                word = "".join(c for c in ud.normalize("NFC", word)
                               if c != "ـ" and not ("\u064b" <= c <= "\u0652" or c == "\u0670"))
                if not re.fullmatch(r"[ء-غف-يپچڤگ]{2,46}", word):
                    continue
            else:
                word = word.replace("’", "'")
                if not re.fullmatch(r"[A-Za-z]+(?:['-][A-Za-z]+)*", word):
                    continue
                word = word.lower()
            result[word] = max(result.get(word, -1), int(score))
        if process.wait():
            raise ValueError(f"Native dictionary read failed: {path}")
    if not result:
        raise ValueError(f"No usable words: {path}")
    return result, count

def compile_dict(name, locale, entries):
    target = out / (name + "_" + locale + ".dict")
    text = work / (name + "_" + locale + ".combined")
    with text.open("w", encoding="utf-8", newline="\n") as stream:
        stream.write(f"dictionary={name}:{locale},locale={locale},version=1,date=1796928000,description=NATIQ Preview 0.1.1\n")
        for word, score in sorted(entries.items()):
            stream.write(f" word={word},f={min(255,max(1,score))}\n")
    subprocess.run(["java", "-Xmx1g", "-jar", str(work / "dicttool_aosp.jar"), "makedict",
                    "-2", "-s", str(text), "-d", str(target)], check=True)
    if target.read_bytes()[:6] != bytes.fromhex("9bc13afe00ca"):
        raise ValueError(f"Unexpected AOSP format: {target}")
    verified, terminals = read(target, locale)
    if len(verified) != len(entries) or terminals != len(entries) or any(
        score != min(255, max(1, entries[word])) for word, score in verified.items()
    ):
        raise ValueError(f"Native round-trip mismatch: {target}")
    return dict(file=target.name, terminals=terminals, usable=len(verified),
                bytes=target.stat().st_size, sha256=digest(target), locale=locale, format=202)

ar, ar_count = read(work / "main_ar__experimental.dict", "ar")
us, us_count = read(base / "main_en-US.dict", "en")
gb, gb_count = read(base / "main_en-GB.dict", "en")
us_src, us_source_count = read(work / "main_en_us__experimental.dict", "en")
gb_src, gb_source_count = read(work / "main_en_gb__experimental.dict", "en")
baseline = set(us) | set(gb)
# One shared, deduplicated add-on: require corroboration in both redistributable
# locale sources and keep the installed US/GB main binaries byte for byte.
extra = {w: max(12, min(120, min(us_src[w], gb_src[w]))) for w in us_src.keys() & gb_src.keys()
         if w not in baseline and len(w) >= 3 and min(us_src[w], gb_src[w]) >= 8}
assert len(ar) > 250_000 and len(extra) > 10_000
assert {"الكتاب", "مستشفى", "برنامج"} <= ar.keys()
ar_file, en_file = compile_dict("main", "ar", ar), compile_dict("natiqlex", "en", extra)

def coverage(words, prefixes):
    result = {p: sum(w.startswith(p) for w in words) for p in prefixes}
    return result

def packaged(path, entries, terminal_count, locale):
    return dict(file=path.name, terminals=terminal_count, usable=len(entries),
                bytes=path.stat().st_size, sha256=digest(path), locale=locale, format=202)

report = dict(revision=rev, source_terminals=dict(ar=ar_count, en_US=us_source_count, en_GB=gb_source_count),
              source_clean_unique=dict(ar=len(ar), en_US=len(us_src), en_GB=len(gb_src)),
              assets=[ar_file, packaged(base / "main_en-US.dict", us, us_count, "en-US"),
                      packaged(base / "main_en-GB.dict", gb, gb_count, "en-GB"), en_file],
              en_baseline_unique_union=len(baseline), en_new_unique=len(extra),
              en_final_unique_union=len(baseline) + len(extra),
              prefix_inventory_ar=coverage(ar, ["م","الم","است","كتب"]),
              prefix_inventory_en_before=coverage(baseline, ["com","pro","inter","trans"]),
              prefix_inventory_en_after=coverage(baseline | extra.keys(), ["com","pro","inter","trans"]))
audit.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(audit.read_text(encoding="utf-8"))
