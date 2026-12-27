# SPDX-License-Identifier: GPL-3.0-only
"""Generate a JVM probe in the given work directory. UD test texts are evaluation only."""
from pathlib import Path
import sys,re,random,subprocess,hashlib
work=Path(sys.argv[1])
src=Path('app/src/main/java/helium314/keyboard/latin')
base='f2f6f922ad544023c6d9ed7e8ed445d6a0df111a'
code='class NgramContext(val w:List<String>){fun getNthPrevWord(n:Int)=w.getOrNull(w.size-n)}\n'
for version in ('Old','New'):
 def read(name):
  p=src/(name+'.kt')
  return p.read_text() if version=='New' else subprocess.check_output(['git','show',base+':'+str(p)]).decode()
 body=read('NatiqContinuations')
 code+=(body[body.index('internal object'):body.index('    @JvmStatic fun fillTypedOnly')]+'}\n'+read('ContextBank').split('package helium314.keyboard.latin')[1]).replace('NatiqContinuations',version).replace('ContextBank',version+'Bank')+'\n'
code+=read('ArabicRelations').split('package helium314.keyboard.latin')[1]
data=[]
def rows(lines,lang):
 result={}
 for line in lines:
  words=line.lower().split()
  for i in range(2,len(words)):
   parts=words[max(i-3,0):i+1]
   if all(re.fullmatch('[ء-ي]+' if lang=='ar' else '[a-z]+',w) for w in parts):
    result.setdefault(' '.join(parts[:-1]),parts[-1])
 samples=list(result.items())
 random.Random(107).shuffle(samples)
 return samples
for lang,n in [('ar',300),('en',200)]:
 f=work/(lang+'.ud')
 print(f.name,hashlib.sha256(f.read_bytes()).hexdigest())
 samples=rows([x[9:] for x in f.read_text().splitlines() if x.startswith('# text = ')],lang)
 data.extend((lang,lang,x,y) for x,y in samples[:n])
 for i,(x,y) in enumerate(samples[n:n+50]):
  prefix=('ok ' if lang=='ar' else 'تمام ') if i%2 else ''
  data.append(('mix',lang,prefix+' '.join(x.split()[-2:])+('' if i%2 else ('،' if lang=='ar' else ',')),y))
data.extend(('ye','ar',x,y) for x,y in rows(Path(__file__).with_name('yemen.txt').read_text().splitlines(),'ar')[:200])
assert len(data)==800
(work/'samples').write_text('\n'.join('\t'.join(x) for x in data))
code+="""
fun main(args:Array<String>){
 val samples=java.io.File(args[0]).readLines().map{it.split("\\t")}.groupBy{it.first()}
 val f=if(args[1]=="106") Old::candidates else New::candidates
 val runtime=Runtime.getRuntime()
 fun used():Long { System.gc(); Thread.sleep(100); return runtime.totalMemory()-runtime.freeMemory() }
 val before=used()
 for((group,items) in samples){
  val elapsed=mutableListOf<Long>()
  var dup=0
  var covered=0
  val ranks=items.map{(_,lang,text,y)->
   val ctx=NgramContext(text.split(" "))
   val start=System.nanoTime()
   val r=f(ctx,lang,"").take(50).map{it.lowercase()}
   elapsed.add(System.nanoTime()-start)
   if(r.isNotEmpty()) covered++
   if(r.distinct().size<r.size)dup++
   r.indexOf(y)
  }
  println(args[1]+" "+group+" n="+items.size+" top135="+listOf(1,3,5).map{k->ranks.count{it in 0 until k}}+" mrr="+ranks.map{if(it<0)0.0 else 1.0/(it+1)}.average()+" coverage="+covered+" duplicateRows="+dup+" medianNs="+elapsed.sorted()[elapsed.size/2])
 }
 println("approx retained JVM bytes="+(used()-before))
}
"""
(work/'Probe.kt').write_text(code)
