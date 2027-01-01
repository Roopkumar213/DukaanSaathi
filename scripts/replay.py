"""Render the seven successful ReviewDemoTest turns to a standalone offline recording."""
from pathlib import Path
from html import escape
import sys

lines = Path(sys.argv[1]).read_text(encoding="utf-8").splitlines()
events = [s.split(" ", 2)[2] for s in lines if s.startswith("REVIEW ")]
if len(events)!=7 or "sale_finalized" not in events[5] or "error" not in events[6] or not any("BUILD SUCCESS" in s for s in lines):
    sys.exit("Requires the full log of one passing review run")
cards=[]
for index,event in enumerate(events):
    q,a=event.split(" => ",1)
    kind,answer=a.split(" ",1)
    label=["Quote","Follow-up","Availability","Review only","Review only","Committed once","Duplicate blocked"][index]
    stock=94 if index>=5 else 99
    cards.append(f"""<article><small>{index+1} / 7 &nbsp; · &nbsp; {label}</small>
    <h2>{escape(q if index<5 else "Confirm sale" if index==5 else "Repeat confirmation")}</h2>
    <p>{escape(answer.strip())}</p>
    <footer>Rice &nbsp; {stock} kg &nbsp; · &nbsp; Sugar &nbsp; 10 kg &nbsp; · &nbsp; Bills &nbsp; {int(index>=5)}</footer></article>""")
page="""<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>DukaanSaathi · Review replay</title>
<style>body{background:#f6f5ec;color:#0d3739;margin:8vh auto;width:min(90%,750px);font:17px/1.6 system-ui}
h1{font:bold 2.4rem Georgia;margin:0}article{margin:2rem 0;background:white;padding:clamp(16px,5vw,44px);border-radius:24px;box-shadow:0 10px 35px #134d3a0d}
small{font-weight:700;color:#087063;letter-spacing:.06em;text-transform:uppercase}
h2{font-size:clamp(1.25rem,4vw,1.7rem);line-height:1.3}p{background:#dcf4e9;padding:18px;border-radius:16px;font-size:1.2rem}
footer{border-top:1px solid #ccc;padding-top:1rem}button{font:inherit;padding:.6rem 1.4rem;border-radius:14px;border:0;background:#103c40;color:white;cursor:pointer}
button:disabled{opacity:.45}nav{display:flex;justify-content:space-between}</style>
<h1>DukaanSaathi</h1>Offline replay · Local WebSocket + MongoDB · Scripted AI plans<br>
Synthetic shop &nbsp; / &nbsp; Rice ₹50/kg &nbsp; / &nbsp; Sugar ₹100/kg
<main aria-live="polite">"""+"".join(cards)+"""</main>
<nav><button id="prev">Previous</button><button id="next">Next turn →</button></nav>
<script>
const cards=[...document.querySelectorAll('article')],back=document.querySelector('#prev'),forward=document.querySelector('#next');
let pos=0;function show(n){pos=n;cards.forEach((c,i)=>c.hidden=i!==pos);back.disabled=!pos;forward.textContent=pos===6?'Replay':'Next turn →'}
back.onclick=()=>show(pos-1);forward.onclick=()=>show((pos+1)%7);show(0)
</script></html>"""
Path("docs/review-demo.html").write_text(page,encoding="utf-8")
