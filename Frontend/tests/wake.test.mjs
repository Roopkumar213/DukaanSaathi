import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import {detector, matches} from '../src/hooks/wake.ts'
test('silence, clicks and continuous noise do not wake',()=>{
 const feed=detector(()=>assert.fail('not a wake phrase'))
 for(const n of [0,800,48000]){feed(new Float32Array(n).fill(0.3));feed(new Float32Array(16000))}
})
test('synthetic name recognition',{skip:!process.env.WAKE_AUDIO},()=>{
 function say(rate,word,noise=0){
   const buf=fs.readFileSync(process.env.WAKE_AUDIO+'/'+rate+'-'+word+'.raw')
   let result=[]
   const feed=detector(p=>result=p)
   let seed=12345
   const signal=Float32Array.from(new Int16Array(buf.buffer,buf.byteOffset,buf.length/2),v=>{
     seed=(seed*16807)%2147483647
     return v/32768+noise*(seed/2147483647-0.5)
   })
   feed(signal)
   feed(new Float32Array(16000))
   return result
 }
 for(const name of ['Mitra','Neha']){
   const samples=[name,'Hey '+name].flatMap(word=>[say(-1,word),say(1,word)])
   for(const rate of [0,2]){
    for(const word of [name,'Hey '+name,'meter','sugar','rice','hello','hey','Mira','milk','two kg rice','Mitra is here','Hey Siri','water','total','how much','Mister','bill','Mithun','hey friend']){
      for(const noise of [0,0.004]){
      const p=say(rate,word,noise)
      assert.equal(!!matches(samples,p),word===name||word==='Hey '+name, [name,rate,word,noise].join(' '))
      }
    }
   }
 }
})
