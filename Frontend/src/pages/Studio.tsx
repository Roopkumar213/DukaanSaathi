import {useEffect,useRef,useState} from 'react'
import {Link} from 'react-router-dom'
import {Brand,ThemeSwitcher} from '../components/Aurora'
import './studio.css'
import CounterView from '../components/CounterView'

const chapters=[
 ['Voice billing','“Two milks and one bread.”','Milk 2 × ₹30  +  Bread ₹30','Review bill · ₹90'],
 ['Inventory','One less bag of rice.','Rice · 5 kg bags · 4 → 3','Below reorder level of 4'],
 ['Khata','“How much does Ramesh owe?”','Credit ₹500 · Repaid ₹200','Balance ₹300'],
 ['Payments','Check the amount first.','₹90 requested · ₹80 received','₹10 short · Review required'],
 ['Overview','Close the day.','Cash ₹600 · UPI ₹350','Collected ₹950']
]
const languages=['రెండు పాల ప్యాకెట్లు అమ్మాను.','दो दूध के पैकेट बेच दिए।','ಎರಡು ಹಾಲಿನ ಪ್ಯಾಕೆಟ್ ಮಾರಿದೆ.','இரண்டு பால் பாக்கெட் விற்றேன்.','I sold two milk packets.','Do milk packets beche.']
export default function Studio(){
 const [chapter,setChapter]=useState(0)
 const [lang,setLang]=useState(0)
 const canvas=useRef<HTMLCanvasElement>(null)
 useEffect(()=>{
  const el=canvas.current!
  if(matchMedia('(prefers-reduced-motion: reduce), (max-width: 767px)').matches)return
  let closed=false,dispose=()=>{}
  const timer=setTimeout(()=>import('./studioView').then(({mount})=>{
   if(!closed)dispose=mount(el)
  }).catch(()=>{}),1000)
  return ()=>{closed=true;clearTimeout(timer);dispose()}
 },[])
 const [title,command,items,total]=chapters[chapter]
 return <div className="studio">
 <header><Brand/><a href="#demo">How it works</a><a href="#languages">Languages</a><ThemeSwitcher/><Link to="/login">Sign in</Link><Link className="buy" to="/register">Get started</Link></header>
 <main><section className="showroom">
 <div className="hero-copy">
 <span className="voice-label"><i aria-hidden="true" />Voice billing for kirana stores</span>
 <h1>Your shop.<br/><em>Just talk.</em></h1>
 <p>Record sales, track stock and manage khata in the language you speak.</p>
 <div><Link className="buy" to="/register">Get started ↗</Link> <a href="#demo">Watch it work ↓</a></div>
 </div>
 <figure><img src="/studio.webp" alt="Miniature kirana with stocked shelves and a wooden billing counter"/><canvas ref={canvas} aria-hidden="true"/></figure>
 </section>
 <section id="demo"><h2>Try a day at the counter.</h2><small>INTERACTIVE DEMO · SAMPLE DATA</small>
 <nav>{chapters.map(([label],i)=><button key={label} aria-pressed={chapter===i} onClick={()=>setChapter(i)}>{label}</button>)}</nav>
 <div className="counter-demo">
 <CounterView model={['receipt-printer','inventory-shelf','khata-ledger','payment-phone','pos-terminal'][chapter]}/>
 <article aria-live="polite"><small>{title}</small><h2>{command}</h2><p>{items}</p><strong>{total}</strong></article></div></section>
 <section id="languages"><h2>Speak your language.</h2>
 <select aria-label="Example language" value={lang} onChange={e=>setLang(Number(e.target.value))}>{['తెలుగు','हिन्दी','ಕನ್ನಡ','தமிழ்','English','Hinglish'].map((l,i)=><option key={l} value={i}>{l}</option>)}</select>
 <p aria-live="polite">{languages[lang]}</p>Example bill · Two milk packets · ₹60</section>
 <footer><h2>Start with a conversation.</h2><Link className="buy" to="/register">Get started ↗</Link> <Link to="/privacy-policy">Privacy</Link> <Link to="/terms-of-service">Terms</Link></footer></main></div>
}
