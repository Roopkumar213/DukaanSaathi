import {useRef,useEffect} from 'react'
export default function CounterView({model}:{model:string}){
 const ref=useRef<HTMLCanvasElement>(null)
 useEffect(()=>{
  const canvas=ref.current!
  let closed=false,cleanup=()=>{}
  const observer=new IntersectionObserver(([entry])=>{
   if(!entry.isIntersecting)return
   observer.disconnect()
   import('../pages/studioView').then(({mount})=>{
    if(!closed)cleanup=mount(canvas,model)
   }).catch(()=>{})
  })
  observer.observe(canvas)
  return ()=>{closed=true;observer.disconnect();cleanup()}
 },[model])
 return <canvas key={model} ref={ref} className="counter-model" aria-hidden="true"/>
}
