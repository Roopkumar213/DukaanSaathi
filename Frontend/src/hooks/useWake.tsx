import {useEffect,useRef,useState} from 'react'
import {detector,distance,matches,type Profile,type Pattern} from './wake'
import {useApp} from '../store'
import {useAuth} from '../context/AuthContext'

function load(key:string):Profile|null{
  try{
    const p=JSON.parse(localStorage.getItem(key)??'null')
    if(typeof p?.name==='string' && p.samples?.length===4 && p.samples.every((s:Pattern)=>
      Array.isArray(s) && s.length>=8 && s.length<=100 &&
      s.every(row=>Array.isArray(row)&&row.length===20&&row.every(Number.isFinite))))return p
  }catch{ /* Invalid or unavailable storage: leave microphone off. */ }
  return null
}

export function useWake(){
  const {user,demo}=useAuth()
  const {page,navigate,searchOpen}=useApp()
  const key='wake.v1.'+JSON.stringify([user?.shopId,user?.id])
  const [profile,setProfile]=useState(()=>load(key))
  const [enabled,setEnabled]=useState(()=>!!profile && localStorage.getItem(key+'.on')==='yes')
  const [visible,setVisible]=useState(!document.hidden)
  const [listening,setListening]=useState(false)
  const [error,setError]=useState('')
  const [training,setTraining]=useState('')
  const [count,setCount]=useState(0)
  const [hint,setHint]=useState('')
  const samples=useRef<Pattern[]>([])
  const allowed=!!user?.shopId && !!user.id && !demo
  const setup=training!=='' && page==='settings'
  const active=allowed && visible && !searchOpen && (setup || (enabled && !!profile &&
    !['ai-assistant','add-product','sale-detail','product-detail','customer-detail'].includes(page)))
  function enable(on:boolean){
    setError('')
    setEnabled(on)
    try{localStorage.setItem(key+'.on',on?'yes':'no')}catch{setError('Unable to save the listening preference.')}
  }
  function cancel(){
    setTraining('')
    setCount(0)
    samples.current=[]
    setHint('')
  }
  useEffect(()=>{
    const change=()=>setVisible(!document.hidden)
    const sync=(event:StorageEvent)=>{
      if(event.key===key || event.key===key+'.on' || event.key===null){
        cancel()
        setProfile(load(key))
        setEnabled(false)
      }
    }
    window.addEventListener('storage',sync)
    document.addEventListener('visibilitychange',change)
    return ()=>{document.removeEventListener('visibilitychange',change);window.removeEventListener('storage',sync)}
  },[key])
  useEffect(()=>{if(page!=='settings'||!visible||searchOpen)cancel()},[page,visible,searchOpen])
  useEffect(()=>{
    if(!active)return
    let closed=false
    let context:AudioContext|undefined, mic:MediaStream|undefined, processor:ScriptProcessorNode|undefined
    const stop=()=>{
      if(closed)return
      closed=true
      if(processor){processor.onaudioprocess=null;processor.disconnect()}
      mic?.getTracks().forEach(t=>t.stop())
      void context?.close()
      setListening(false)
    }
    const fail=(message:string)=>{
      if(closed)return
      stop()
      cancel()
      enable(false)
      setError(message)
    }
    const feed=detector(pattern=>{
      if(closed || document.hidden)return
      if(setup){
        const n=samples.current.length
        if(n%2 && distance(samples.current[n-1],pattern)>0.37){
          setHint('That sounded different. Repeat the same phrase at the same distance.')
          return
        }
        samples.current.push(pattern)
        setHint('')
        setCount(n+1)
        if(n!==3)return
        const next={name:training,samples:samples.current}
        try{localStorage.setItem(key,JSON.stringify(next))}
        catch{return fail('Could not save the patterns. Check device storage.')}
        stop()
        setProfile(next)
        cancel()
        enable(true)
        return
      }
      if(!profile || document.querySelector('dialog[open],[role="dialog"],input:focus,textarea:focus,[contenteditable="true"]:focus'))return
      if(matches(profile.samples,pattern)){
        stop()
        navigate('ai-assistant',{action:'wake'})
      }
    })
    async function begin(){
      try{
        context=new AudioContext({sampleRate:16000})
        const resumed=context.resume().catch(()=>fail("Audio paused. Tap Enable to retry."))
        const stream=await navigator.mediaDevices.getUserMedia({audio:{
          channelCount:1,echoCancellation:true,noiseSuppression:true,autoGainControl:true
        }})
        if(closed){stream.getTracks().forEach(t=>t.stop());return}
        mic=stream
        if(context.state==='suspended'){
          const timer=setTimeout(()=>fail('Tap Enable to resume voice wake-up.'),2500)
          await resumed
          clearTimeout(timer)
        }
        if(closed)return
        const source=context.createMediaStreamSource(stream)
        processor=context.createScriptProcessor(1024,1,1)
        processor.onaudioprocess=e=>{if(!closed)feed(e.inputBuffer.getChannelData(0))}
        source.connect(processor)
        processor.connect(context.destination)
        stream.getAudioTracks()[0].onended=()=>fail('Microphone disconnected. Tap Enable to retry.')
        setListening(true)
      }catch{fail('Microphone unavailable. Allow microphone access and use HTTPS or localhost.')}
    }
    void begin()
    const timer=setup?setTimeout(()=>fail('Setup timed out. Try again in a quieter place.'),60000):undefined
    return ()=>{clearTimeout(timer);stop()}
  },[active,setup,training,profile,key,navigate])
  return {allowed,profile,enabled,enable,training,count,listening,error,cancel,hint,
    start:(name:string)=>{cancel();enable(false);setTraining(name)},
    forget:()=>{cancel();enable(false);setProfile(null);localStorage.removeItem(key)}}
}

export type Wake=ReturnType<typeof useWake>

export function WakeSettings({wake:w}:{wake:Wake}){
  const [name,setName]=useState(w.profile?.name??'Mitra')
  if(!w.allowed)return null
  const button='rounded-xl px-4 py-2.5 text-sm font-semibold bg-teal-800 text-white disabled:opacity-50'
  return <section className="rounded-2xl border border-teal-200 bg-teal-50 p-4 text-slate-900 space-y-3">
    <h3 className="font-bold">Voice wake-up</h3>
    <p className="text-sm">Say the name or “Hey” and the name, then pause. Wait for the assistant to open before speaking your request.</p>
    <p className="text-xs">While this app is visible, the microphone listens locally. Four sound patterns stay on this device for your account. After wake-up, normal assistant speech processing starts. Similar sounds may also activate it.</p>
    {w.training ? <>
      <div role="status" className="rounded-xl bg-white p-4">
        <span className="text-xs">Recording {w.count+1} of 4</span>
        <p className="font-bold text-lg">{w.listening ? 'Say “'+(w.count>=2?'Hey ':'')+w.training+'”' : 'Waiting for microphone…'}</p>
        <p className="text-sm">{w.hint||'Say just the phrase once, then wait for the next prompt.'}</p>
      </div>
      <button type="button" className={button} onClick={w.cancel}>Cancel setup</button>
    </> : <>
      {w.profile && <div className="flex flex-wrap gap-3 items-center">
        <span role="status" className="text-sm">{w.profile.name} · {w.listening?'Listening':w.enabled?'Starting…':'Off'}</span>
        <button type="button" className={button} onClick={()=>w.enable(!w.enabled)}>{w.enabled?'Turn off':'Enable'}</button>
        <button type="button" className="text-sm underline" onClick={w.forget}>Delete patterns</button>
      </div>}
      <label className="block text-sm">Assistant name
        <input className="block w-full mt-1 rounded-xl border bg-white p-3" value={name} maxLength={30}
          onChange={e=>setName(e.target.value)}/>
      </label>
      <button type="button" className={button} disabled={!/^[\p{L}][\p{L}\p{M} '\-]{1,29}$/u.test(name.trim())}
        onClick={()=>w.start(name.trim())}>{w.profile?'Record again':'Set up voice wake-up'}</button>
      <p className="text-xs">Choose a distinctive name. Record each phrase twice in your own voice. Completing setup enables listening.</p>
    </>}
    {w.error && <p role="alert" className="text-sm text-red-800">{w.error}</p>}
  </section>
}
