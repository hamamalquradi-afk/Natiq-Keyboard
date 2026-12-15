# SPDX-License-Identifier: GPL-3.0-only
"""Run from tools/natiq-translation. Mean of sentence chrF2 scores, equal order weights."""
import json,statistics,re
from collections import Counter
from pathlib import Path

def score(a,b):
    a,b=(''.join(x.split()) for x in (a,b))
    def grams(x,n):
        return Counter(x[i:i+n] for i in range(len(x)-n+1))
    p,r=[],[]
    for n in range(1,min(6,len(a),len(b))+1):
        x,y=grams(a,n),grams(b,n)
        hits=sum((x&y).values())
        p.append(hits/sum(x.values()))
        r.append(hits/sum(y.values()))
    if not sum(p):return 0
    u,v=map(statistics.mean,(p,r))
    return 500*u*v/(4*u+v)

def nums(s):
    return [int(x) for x in re.findall(r'\d+',s)]

print('version direction count chrF2 digit_sequences_exact cold+first_ms warm_median_ms warm_p95_ms RSS_MiB mean_CPU_ms')
for v in ('2.1','2.2'):
    for d in ('ar','en'):
        rows=list(map(json.loads,Path(v+'-'+d+'.jsonl').read_text().splitlines()))
        warm=sorted(x['ms'] for x in rows[1:])
        digits=[nums(x['out'])==nums(x['text']) for x in rows if nums(x['text'])]
        print(v,d,len(rows),round(statistics.mean(score(x['out'],x['ref']) for x in rows),2),
              f'{sum(digits)}/{len(digits)}',*(round(f,2) for f in (rows[0]['ms'],statistics.median(warm),
              warm[94],max(x['kb'] for x in rows)/1024,statistics.mean(sum(x['cpu'].values())/1000 for x in rows))))
