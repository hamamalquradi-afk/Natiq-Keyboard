# Offline model candidates

The [operator's GGML model collection](https://huggingface.co/ggerganov/whisper.cpp) provides multilingual MIT-licensed weights, separated from source and from the APK. `models/manifest.json` pins the collection revision, exact byte size, direct URL and published SHA-256 of each file. The initial candidate is Small Q5_1; Base Q5_1 is the lighter fallback and Tiny Q5_1 is an emergency comparison. Medium and Large V3 Turbo are benchmark comparators, not defaults.

Run `scripts/download-models.sh small` or `scripts/download-models.sh base` using Python 3.11+. The script stores a temporary file and publishes it locally only when size and SHA-256 match. No model files should be committed. An Android download UI is outside this initialization task.

Upstream's approximate **non-quantized** memory reference is ~273 MB Tiny, ~388 MB Base, ~852 MB Small, ~2.1 GB Medium, and ~3.9 GB Large (not a Turbo measurement). Quantized disk sizes are not Android RAM measurements. Test first on ARM64 CPU with short Arabic, Yemeni-dialect and English clips and measure exact peak memory, end-of-speech latency, WER/CER and punctuation. Do not present a quantized peak RAM or Yemeni accuracy claim until measured on a device.
