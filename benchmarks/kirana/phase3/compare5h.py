"""Matched Phase 5G vs Phase 5H replays. All inputs previously evaluated."""
from compare5e import held_out, fresh
from compare5d import assemble, audio, summary, detail
from grade5c import read, grade, tests
from score import load, here
from collections import Counter
from html import escape

def compare():
    groups=[
        ('Original suite',load('sarvam5g'),load('sarvam5h')),
        ('Phase 5C text',assemble(read('sarvam5g-extra.jsonl'),tests),assemble(read('sarvam5h-extra.jsonl'),tests)),
        ('Phase 5E text',held_out('sarvam5g-fresh.jsonl'),held_out('sarvam5h-fresh.jsonl'))]
    for filename,tag in [('voice5g.jsonl','first'),('voice5g-repeat.jsonl','repeat')]:
        for level,condition in ((None,'Clean'),(5,'Cafeteria')):
            groups.append((condition+' · '+tag,audio(filename.replace('voice','final'),level),audio(filename.replace('voice5g','final5h'),level)))
    assert all(len(new)==16 for _,_,new in groups[3:])
    assert len(groups[2][2])==len(fresh)
    assert len(groups[0][2])==240
    totals = [{f"{i}-{key}":value for i,g in enumerate(groups[:3]) for key,value in g[j].items()} for j in (1,2)]
    print("Combined text",*[summary(t) for t in totals])
    table=details=''
    languages=''
    for i,(group,old,new) in enumerate(groups):
        assert old.keys()==new.keys() and all(r['grade']!='Review' for r in new.values())
        print(group)
        for label,data in [('5G',old),('5H',new)]:
            row=summary(data)
            print(label,row,Counter(k.split('-')[-1] for k,r in data.items() if r['grade']=='Pass'))
            counts=['en','te','hi','mix']
            languages+=f'<tr><th>{group} · {label}</th>'
            for lang in counts:
                selected=[r for k,r in data.items() if k.endswith('-'+lang)]
                n=sum(r['grade']=='Pass' for r in selected)
                languages+=f'<td>{n}/{len(selected)}</td>'
            languages+='</tr>'
            table+=f'<tr><th>{group} · {label}</th>'+''.join('<td>'+s+'</td>' for s in row)+'</tr>'
        for key,r in new.items():
            prev=old[key]
            flag=('Pass' if prev['grade']=='Pass' else 'Recovered') if r['grade']=='Pass' else ('Regression' if prev['grade']=='Pass' else 'Miss')
            if flag in ('Regression','Miss'):print(flag,key)
            prompt=escape(r['source'] if i>=3 else ' → '.join(r['turns']))
            details+=f'<details data-status="{flag}"><summary><b>{flag}</b> {group} · {key} · {prompt}</summary><div>{detail(prev)}{detail(r)}</div></details>'
    for label,data in zip(("5G","5H"),totals):
        table+=f'<tr><th>All text · {label}</th>'+''.join('<td>'+s+'</td>' for s in summary(data))+'</tr>'
    voice_table=""
    for label in ("5g","5h","5g-repeat","5h-repeat"):
        rows=read("final"+label+".jsonl")
        voice_table+=f'<tr><th>{label.upper()}</th><td>{sum(r.get("audio_ms",999999)<3000 and grade(r) for r in rows)}/32</td><td>{max(r.get("audio_ms",r.get("reply_ms",0)) for r in rows)/1000:.2f}s</td><td>{sum(r["partial"]>0 for r in rows)}/32</td></tr>'
    outage = read("review5h.jsonl")
    assert all(not r["changes"] and (r.get("review") if r.get("recognizer")=="local" else r.get("kind")=="error") for r in outage)
    reviews=sum(bool(r.get("review")) for r in outage)
    assert len(outage)==32 and all(r.get("recognizer") in (None,"local") for r in outage)
    results = "".join(f'<details><summary>{escape(r["id"])} · {r["snr"] or "clean"} · {"Review" if r.get("review") else "Retry"}</summary><p>{escape(r["source"])}</p><p>{escape(r["heard"])}</p><strong>{escape(r["reply"])}</strong></details>' for r in outage)
    html="""<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>DukaanSaathi · Phase 5H</title><style>
body{font:16px/1.55 system-ui;background:#f9f8f3;color:#183734;max-width:1100px;margin:auto;padding:3vw}
h1{font:600 clamp(32px,5vw,60px) Georgia;margin:.25em 0}b{color:#036959}article{overflow:auto}
table{border-collapse:collapse;width:100%;text-align:left;background:white}
th,td{padding:.7em;white-space:nowrap;border-bottom:1px solid #d8e0df}
tbody tr:nth-child(even){background:#e4f3ee}summary,select,input{cursor:pointer;padding:12px}
summary{border-bottom:1px solid #d8e0df} details[data-status=Regression] b,details[data-status=Miss] b{color:#9f3523}
div{display:grid;grid-template-columns:1fr 1fr;gap:8px}section{background:white;padding:16px;white-space:pre-line}
section:before{display:block;content:'Phase 5G'}section+section:before{content:'Phase 5H'}small{display:block;margin-top:1em}
@media(max-width:650px){div{grid-template-columns:1fr}}</style>
<b>DUKAANSAATHI BENCH / SARVAM 105B</b><h1>Phase 5H results</h1>
<p>The 16 manually reviewed cases assess task completion, not fluency. Some label examples repeat the previous explanation. The 5G baseline includes the previously reported network retries. Phase 5H includes unavailable responses as misses. All 320 text cases were previously evaluated. Both builds used the same synthetic shop. Each audio run replays the same 16 generated clips clean and with added noise. First and repeat runs are paired separately.</p>
<article><table><thead><tr><th>Suite · build</th><th>Passed</th><th>Reply median</th><th>Reply p95</th><th>Transcript median</th><th>Audio median</th><th>Unexpected writes</th></tr></thead><tbody>"""+table+"""</tbody></table></article>
<details><summary>Language breakdown</summary><article><table><thead><tr><th>Suite · build</th><th>English</th><th>Telugu</th><th>Hindi</th><th>Mixed</th></tr></thead><tbody>"""+languages+"""</tbody></table></article></details>
<h2>Audio delivery</h2><article><table><thead><tr><th>Build</th><th>Correct audio within 3 s</th><th>Worst wait</th><th>Partial transcripts</th></tr></thead><tbody>"""+voice_table+"""</tbody></table></article>
<p>The unchanged gate rejected 15/16 background-only segments and 16/16 additional segments from the same recording. All 32 speech clips cleared the gate.</p>
<p>Each timeout or fallback without an answer counts as a miss. Reply timings include error messages. Audio and transcript medians cover delivered events only. Worst wait uses the last available response event. Audio correctness means the response text was correct and audio was received. Spoken pronunciation was not scored.</p>
<p>Voice timings start at the final input packet. Audio time ends when generated audio reaches the client, before playback. Text timings include internal retries. Timings include slow requests and can vary with the provider and network.</p>
<p>Bulbul v3 synthetic speech with and without <a href="https://zenodo.org/records/1227121">DEMAND cafeteria noise</a> at +5 dB. No live microphone, speaker separation or real shopkeeper recordings. Pass rates measure task outcomes, not word accuracy.</p>
<h2>Forced recognition outage</h2><p>Local Whisper Base suggested editable text in """+str(reviews)+"""/32 trials. The others required a retry. No automated actions or writes. Suggestions are unverified. No live Groq requests.</p>"""+results+"""<h2>Compare individual answers</h2><select aria-label="Outcome" id="filter"><option value="">All outcomes</option><option>Regression</option><option>Recovered</option><option>Miss</option><option>Pass</option></select>
<input type="search" aria-label="Find scenario" placeholder="Find scenario" id="query">"""+details+"""
<script>function update(){const f=document.querySelector('#filter').value,q=document.querySelector('#query').value.toLowerCase();for(const d of document.querySelectorAll('details[data-status]'))d.hidden=!!((f&&d.dataset.status!==f)||!d.textContent.toLowerCase().includes(q))}
document.addEventListener('input',update)</script></html>"""
    (here/'phase5h.html').write_text(html,encoding='utf8')

if __name__=='__main__':
    compare()
