import {TranslatorBacking,LatencyOptimisedTranslator} from './package/translator.js'
import fs from 'node:fs'
const from=process.argv[2],to=from=='ar'?'en':'ar',p=from+to;
class Local extends TranslatorBacking {
 async loadModelRegistery(){return [{from,to}]}
 async loadTranslationModel(){
  const read=name=>new Uint8Array(fs.readFileSync(name)).buffer
  return {model:read('model.'+p+'.intgemm.alphas.bin'),shortlist:read('lex.50.50.'+p+'.s2t.bin'),vocabs:[read('vocab.'+p+'.spm')],config:{}}
 }
}
let t=performance.now(),cpu=process.cpuUsage()
const engine=new LatencyOptimisedTranslator({},new Local({cacheSize:0,useNativeIntGemm:false}))
const data=process.argv[3]?JSON.parse(fs.readFileSync(process.argv[3])):[['test','أين أقرب مستشفى؟','Where is the nearest hospital?']]
for(const [group,ar,en] of data){
 const text=from=='ar'?ar:en
 const response=await engine.translate({from,to,text,html:false})
 console.log(JSON.stringify({group,text,ref:from=='ar'?en:ar,out:response.target.text,ms:performance.now()-t,cpu:process.cpuUsage(cpu),kb:process.resourceUsage().maxRSS}))
 t=performance.now();cpu=process.cpuUsage()
}
await engine.delete()
