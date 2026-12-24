import {WebGLRenderer,OrthographicCamera,DirectionalLight,HemisphereLight,Scene,Mesh,SRGBColorSpace} from 'three'
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js'
import {AnimationMixer,Box3,Vector3,LoopOnce} from 'three'
export function mount(el:HTMLCanvasElement,model='dukaansaathi-store'){
 let frame=0
 const renderer=new WebGLRenderer({canvas:el,alpha:true,antialias:true})
 renderer.outputColorSpace=SRGBColorSpace
 const scene=new Scene(), camera=new OrthographicCamera(-3.95,3.95,2.9625,-2.9625,.1,40)
 const key=new DirectionalLight(0xffefd4,2.2)
 key.position.set(-4,4,6)
 scene.add(key,new HemisphereLight(0xfff9ee,0xffddbb,1.9))
 let disposed=false,ready=false
 function draw(x=0){
  if(!ready||disposed||document.hidden)return
  camera.position.set(5+x,5.8,12)
  camera.lookAt(0,1.77,0)
  renderer.render(scene,camera)
  el.style.opacity='1'
 }
 function release(node:Scene|import('three').Group){
  node.traverse(o=>{
   if(o instanceof Mesh){
    o.geometry.dispose()
    for(const m of [o.material].flat())m.dispose()
   }
  })
 }
 const resize=new ResizeObserver(()=>{
  renderer.setPixelRatio(Math.min(devicePixelRatio,1.5))
  renderer.setSize(el.clientWidth,el.clientHeight,false)
  draw()
 })
 resize.observe(el)
 new GLTFLoader().load('/'+model+'.glb',g=>{
  if(disposed)return release(g.scene)
  if(model!=='dukaansaathi-store'){
   const bounds=new Box3().setFromObject(g.scene)
   const scale=(model==='market-basket'?6.2:5.5)/bounds.getSize(new Vector3()).length()
   g.scene.scale.setScalar(scale)
   g.scene.position.copy(bounds.getCenter(new Vector3())).multiplyScalar(-scale)
   g.scene.position.y+=1.77
   if(g.animations.length&&!matchMedia('(prefers-reduced-motion: reduce)').matches){
    const mixer=new AnimationMixer(g.scene)
    const action=mixer.clipAction(g.animations[0])
    action.clampWhenFinished=true
    action.setLoop(LoopOnce,1).play()
    let last=performance.now()
    function tick(now:number){
     mixer.update(Math.min(.05,(now-last)/1000));last=now;draw()
     if(action.isRunning())frame=requestAnimationFrame(tick)
    }
    frame=requestAnimationFrame(tick)
   }
  }
  scene.add(g.scene);ready=true;draw()
 },undefined,()=>{el.style.opacity='0'})
 el.onpointermove=e=>draw((e.offsetX/el.clientWidth-.5)*5)
 el.onpointerleave=()=>draw()
 const lost=()=>{el.style.opacity='0'}
 const restored=()=>draw()
 el.addEventListener('webglcontextlost',lost)
 el.addEventListener('webglcontextrestored',restored)
 return ()=>{disposed=true;cancelAnimationFrame(frame);resize.disconnect();release(scene);renderer.dispose()
 el.removeEventListener('webglcontextlost',lost)
 el.removeEventListener('webglcontextrestored',restored)
 el.onpointermove=el.onpointerleave=null}
}
