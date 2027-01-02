// 20 ms at 16 kHz. Keep normalized spectral features, never the original recording.
export type Pattern = number[][]
export type Profile = {name:string; samples:Pattern[]}
const size=320
const windowing=Float32Array.from({length:size},(_,i)=>0.5-0.5*Math.cos(2*Math.PI*i/(size-1)))
const weights=Float32Array.from({length:60},(_,i)=>2*Math.cos(2*Math.PI*(150+i*80)/16000))

function spectrum(frame:Float32Array) {
  const input=frame.map((v,i)=>(v-0.96*(frame[i-1]??v))*windowing[i])
  const energy=weights.map(c=>{
    let prev=0, last=0
    for(let i=0;i<size;i++){
      const next=input[i]+c*prev-last
      last=prev
      prev=next
    }
    return prev*prev+last*last-c*last*prev
  })
  const bins:number[]=[]
  for(let i=0;i<60;i+=3) bins.push(Math.log(1e-9+energy[i]+energy[i+1]+energy[i+2]))
  const mean=bins.reduce((a,b)=>a+b)/bins.length
  const norm=Math.hypot(...bins.map(x=>x-mean))||1
  return bins.map(x=>Math.round((x-mean)*1000/norm))
}

// Dynamic time warping allows moderate variation in speaking speed.
export function distance(a:Pattern,b:Pattern){
  if(!a.length || !b.length || Math.max(a.length,b.length)>1.7*Math.min(a.length,b.length))return Infinity
  let prev=new Float64Array(b.length+1).fill(Infinity)
  prev[0]=0
  for(const row of a){
    const next=new Float64Array(b.length+1)
    next[0]=Infinity
    for(let j=1;j<=b.length;j++){
      let dot=0
      for(let k=0;k<20;k++)dot+=row[k]*b[j-1][k]
      next[j]=1-dot/1e6+Math.min(prev[j-1],prev[j]+0.07,next[j-1]+0.07)
    }
    prev=next
  }
  return prev[b.length]/Math.max(a.length,b.length)
}

export function matches(samples:Pattern[],heard:Pattern){
  return [0,2].some(i=>samples[i] && samples[i+1] &&
    (distance(samples[i],heard)+distance(samples[i+1],heard))/2 < 0.29)
}

export function detector(phrase:(p:Pattern)=>void){
  let floor=0.002, quiet=0, voiced=0, frames:Pattern=[]
  const frame=new Float32Array(size)
  let used=0
  function step(){
    const rms=Math.sqrt(frame.reduce((a,b)=>a+b*b,0)/size)
    const loud=rms>Math.max(0.006,floor*3)
    // Recalibrate if a persistent fan or room noise exceeds the original floor.
    if(!loud && !voiced)floor=0.95*floor+0.05*rms
    else if(frames.length===115)floor=0.96*floor+0.04*Math.min(rms,0.04)
    if(!loud && !voiced)return
    if(loud){voiced++;quiet=0}else quiet++
    if(frames.length<115)frames.push(spectrum(frame))
    if(quiet===16){
      if(voiced>=8 && frames.length<115)phrase(frames.slice(0,-quiet))
      frames=[]
      voiced=quiet=0
    }
  }
  return (block:Float32Array)=>{
    for(const x of block){
      frame[used++]=x
      if(used===size){ used=0;step() }
    }
  }
}
