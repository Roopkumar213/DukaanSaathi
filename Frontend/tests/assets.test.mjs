import {test} from 'node:test'
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js'
import {AnimationMixer} from 'three'
const clips={'dukaansaathi-store':null,'saathi-microphone':'MICROPHONE_ACTIVE','pos-terminal':'PRODUCT_SELECTION','receipt-printer':'RECEIPT_PRINT','khata-ledger':'LEDGER_OPEN','payment-phone':'PAYMENT_SUCCESS','inventory-shelf':'INVENTORY_FOCUS','shopping-basket':'BASKET'}
for(const [file,name] of Object.entries(clips))test(file,async()=>{
 const bytes=readFileSync(new URL('../public/'+file+'.glb',import.meta.url))
 const g=await new GLTFLoader().parseAsync(bytes.buffer.slice(bytes.byteOffset,bytes.byteOffset+bytes.length),'')
 let triangles=0
 g.scene.traverse(o=>{if(o.isMesh)triangles+=(o.geometry.index??o.geometry.attributes.position).count/3})
 assert.ok(triangles>0)
 console.log(file,bytes.length,triangles)
 if(!name)return
 const clip=g.animations.find(a=>a.name===name)
 assert.ok(clip?.duration>0)
 const mixer=new AnimationMixer(g.scene)
 mixer.clipAction(clip).play()
 mixer.update(clip.duration/2)
 assert.ok(clip.tracks.some(t=>new Set(t.values).size>1))
})
