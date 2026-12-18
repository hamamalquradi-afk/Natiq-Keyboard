import subprocess,json,sys,pathlib,statistics
p=pathlib.Path(sys.argv[1])
for v,q,n in [('2.2',p,4),('2.1',p/'old',2)]:
 for lang in ['aren','enar']:
  old=list(map(json.loads,(pathlib.Path('..')/(v+'-'+lang[:2]+'.jsonl')).read_text().splitlines()))
  a=subprocess.run(['./native',lang,str(q),str(n)],input=''.join(x['text']+'\n' for x in old),capture_output=True,text=True,timeout=150)
  print(v,lang,a.returncode,len(a.stdout.splitlines()),a.stderr[:240],a.stdout[:150],flush=True)
  if a.returncode or len(a.stdout.splitlines())!=len(old):continue
  rows=[]
  for x,y in zip(old,a.stdout.splitlines()):
   ms,cpu,kb,out=y.split('\t',3)
   rows.append({**x,'out':out,'ms':int(ms)/1000,'cpu':{'process':float(cpu)},'kb':int(kb)})
  print('match',sum(x['out']==y['out'] for x,y in zip(old,rows)), 'peak',max(x['kb'] for x in rows), 'median',statistics.median(x['ms'] for x in rows))
  pathlib.Path(v+'-'+lang[:2]+'.jsonl').write_text(''.join(json.dumps(row,ensure_ascii=False)+'\n' for row in rows))
