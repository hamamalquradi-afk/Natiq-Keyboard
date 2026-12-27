# Context-only benchmark

Run from a complete checkout with the 1.0.6 application commit present. Supply a scratch directory with the following UTF-8 CoNLL-U test files. These datasets are used only for evaluation and do not ship.

* ar.ud from [UD Arabic PADT](https://github.com/UniversalDependencies/UD_Arabic-PADT/blob/master/ar_padt-ud-test.conllu)
* en.ud from [UD English EWT](https://github.com/UniversalDependencies/UD_English-EWT/blob/master/en_ewt-ud-test.conllu)

```
python3 tools/natiq-evaluation/probe.py "$work"
kotlinc "$work/Probe.kt" -include-runtime -d "$work/bench.jar"
for v in 106 107; do java -jar "$work/bench.jar" "$work/samples" "$v"; done
```

The program extracts the continuation functions from Git, substitutes a list-based previous-word accessor and compares the first 50 predictions with a single observed token. Arabic and English use distinct contexts sampled with seed 107. Mixed examples add punctuation or switch language ahead of a two-token context from disjoint rows. Yemeni examples come from separate authored test messages in yemen.txt. These are small samples, with no native dictionary, user learning, UI or device latency included. Multiple legitimate continuations may miss the recorded token. Timings and heap deltas are indicative only. Production relationships come from the separate Arabic Tatoeba export identified in app/src/main/assets/natiq-tatoeba.txt. To intentionally refresh that table, pass its compressed export to relationships.py after reviewing the source license.

## Local measurements
```
ar.ud d038b211a99d7a7ec54f4b13d55f54fc466ccabe9f6a09264288daefae7d6402
en.ud 5b5df91ca23677345b941dc58d81617753e0d2d8bee12094e2a25cead3c18973
106 ar n=300 top135=[0, 0, 1] mrr=0.0022895823312489984 coverage=73 duplicateRows=0 medianNs=21393
106 mix n=100 top135=[0, 0, 0] mrr=8.382352941176471E-4 coverage=11 duplicateRows=0 medianNs=4757
106 en n=200 top135=[5, 7, 9] mrr=0.03295454545454545 coverage=82 duplicateRows=0 medianNs=8223
106 ye n=200 top135=[4, 4, 5] mrr=0.02584079569628768 coverage=72 duplicateRows=0 medianNs=12910
approx retained JVM bytes=520840
107 ar n=300 top135=[5, 9, 11] mrr=0.025897085938752607 coverage=138 duplicateRows=0 medianNs=26761
107 mix n=100 top135=[2, 2, 2] mrr=0.02167156862745098 coverage=37 duplicateRows=0 medianNs=5739
107 en n=200 top135=[5, 7, 9] mrr=0.03295454545454545 coverage=83 duplicateRows=0 medianNs=5238
107 ye n=200 top135=[4, 4, 6] mrr=0.02741507105860652 coverage=108 duplicateRows=0 medianNs=7641
approx retained JVM bytes=2128680
```
