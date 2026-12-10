# NATIQ Preview 0.1.1 dictionary sources

The two generated version-202 AOSP binary dictionaries are built into the Preview APK. Nothing is downloaded on the phone, and no special dictionary permissions are required. Official branches and non-Preview variants do not include the generated dictionaries.

## Reproduction

On Linux with the project JDK (including JNI headers), g++, make, Python 3 and curl:

    python3 tools/natiq-preview-dictionaries/prepare.py /tmp/natiq-dictionaries

The generated files are staged in `app/src/preview/assets/dicts/`. The script verifies pinned upstream SHA-256s, uses the project's C++ reader to enumerate and re-open output, and emits `dictionary-audit.json`. CI verifies those hashes again against the archive entries in the signed APK. Codeberg is accessed only when preparing build inputs, never from the keyboard. The pinned Java compiler is a build tool, not packaged runtime code.

## Attribution and changes

- **Leipzig Corpora Collection**, University of Leipzig, Institute of Computer Science, [download catalog](https://wortschatz.uni-leipzig.de/en/download/), **CC BY 4.0**: [license text](https://creativecommons.org/licenses/by/4.0/). The upstream packager credits these language lists but does not identify the individual corpus snapshots in its source notices. These previews use only the pinned redistributed snapshots below.
- **Helium314/aosp-dictionaries** revision `ff0cd52be8d9530200fefe8b296c53d4f662091e`, [upstream catalog and attribution](https://codeberg.org/Helium314/aosp-dictionaries/src/commit/ff0cd52be8d9530200fefe8b296c53d4f662091e/README.md). Inputs: `main_ar__experimental.dict`, `main_en_us__experimental.dict`, and `main_en_gb__experimental.dict`. Upstream compiler `dicttool_aosp.jar` is separately pinned; original project/tool notices are retained. The [generation script](../tools/natiq-preview-dictionaries/prepare.py) records the source SHA-256 of each file.
- **NATIQ modifications**: NFC, strip optional Arabic vowels and tatweel, retain distinct letter spellings, reject malformed/non-script/flagged/overlength entries, deduplicate, rebuild the Arabic unigram dictionary. The English supplemental vocabulary uses words corroborated in both English source variants, excludes normalized entries already in either original English dictionary, and compresses ranking to a conservative range. This does not claim the model has observed English n-grams or Arabic dialect corpora beyond those credited. English US/GB main assets were not modified and retain their original prediction metadata. No new dictionary collects private data.
