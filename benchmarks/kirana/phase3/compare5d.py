"""Compare paired Phase 5D results with the saved Phase 5B and 5C baselines."""
from collections import Counter
from html import escape
from statistics import median
from math import ceil
from grade5c import read, grade, tests
from score import load, here

def assemble(records, ids):
    data={}
    for r in records:
        assert r['model']=='sarvam-105b'
        assert all(r[k]==v for k,v in tests[r['id']].items())
        assert r["id"] not in data
        data[r['id']]=dict(r,grade="Pass" if grade(r) else "Miss")
    assert set(data)==set(ids)
    return data

def audio(name,level):
    raw=read(name)
    assert len(raw)==len({(r['id'],r['snr']) for r in raw})==32
    result={}
    for r in raw:
        if r['snr']!=level: continue
        assert r['source']==tests[r['id']]['turns'][0]
        result[r['id']]=dict(r,grade="Pass" if grade(r) else "Miss")
    assert len(result)==16
    return result

def summary(data):
    rows=list(data.values())
    text='answers' in rows[0]
    times=sorted([a['ms'] for r in rows for a in r['answers']] if text else [r['reply_ms'] for r in rows if 'reply_ms' in r])
    def ms(seq): return f'{median(seq)/1000:.2f}s' if seq else '—'
    def speed(key):return ms([r[key] for r in rows if key in r])
    passed=sum(r['grade']=='Pass' for r in rows)
    return [f'{passed}/{len(rows)} ({passed/len(rows):.2%})',ms(times),f'{times[ceil(.95*len(times))-1]/1000:.2f}s',
            speed('asr_ms'),speed('audio_ms'),str(sum(any(r['changes']) for r in rows))]

def detail(r):
    if 'answers' in r:
        turns=[(q,a['text'],a['ms']) for q,a in zip(r['turns'],r['answers'])]
    else:
        turns=[(r['heard'],r['reply'],r.get('reply_ms'))]
    return '<section><b>'+escape(r['grade'])+'</b>'+''.join(
        f'<p>{escape(q)}</p><strong>{escape(a)}</strong><small>{ms} ms</small>' for q,a,ms in turns)+'</section>'

def compare():
    groups=[
        ('Original suite',load('sarvam5b'),load('sarvam5d')),
        ('Phase 5C text',assemble(read('sarvam5c.jsonl'),tests),assemble(read('sarvam5d-extra.jsonl'),tests)),
        ('Clean audio',audio('voice5c.jsonl',None),audio('voice5d.jsonl',None)),
        ('Cafeteria noise',audio('voice5c.jsonl',5),audio('voice5d.jsonl',5))]
    assert len(groups[0][2])==240
    table=details=''
    for i,(group,old,new) in enumerate(groups):
        assert old.keys()==new.keys() and all(r['grade']!='Review' for r in new.values())
        print(group)
        for label,data in [('5C' if i else '5B',old),('5D',new)]:
            row=summary(data)
            print(label,row,Counter(k.split('-')[-1] for k,r in data.items() if r['grade']=='Pass'))
            table+=f'<tr><th>{group} · {label}</th>'+''.join('<td>'+s+'</td>' for s in row)+'</tr>'
        for key,r in new.items():
            prev=old[key]
            flag=('Pass' if prev['grade']=='Pass' else 'Recovered') if r['grade']=='Pass' else ('Regression' if prev['grade']=='Pass' else 'Miss')
            if flag in ('Regression','Miss'):print(flag,key)
            prompt=escape(r['source'] if i>=2 else ' → '.join(r['turns']))
            details+=f'<details data-status="{flag}"><summary><b>{flag}</b> {group} · {key} · {prompt}</summary><div>{detail(prev)}{detail(r)}</div></details>'
    voice_table=""
    for label in ("5c","5d"):
        rows=read("voice"+label+".jsonl")
        voice_table+=f'<tr><th>{label.upper()}</th><td>{sum(r.get("audio_ms",999999)<3000 for r in rows)}/32</td><td>{max(r.get("audio_ms",0) for r in rows)/1000:.2f}s</td><td>{sum(r["partial"]>0 for r in rows)}/32</td></tr>'
    html="""<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>DukaanSaathi · Phase 5D</title><style>
body{font:16px/1.55 system-ui;background:#f9f8f3;color:#183734;max-width:1100px;margin:auto;padding:3vw}
h1{font:600 clamp(32px,5vw,60px) Georgia;margin:.25em 0}b{color:#036959}article{overflow:auto}
table{border-collapse:collapse;width:100%;text-align:left;background:white}
th,td{padding:.7em;white-space:nowrap;border-bottom:1px solid #d8e0df}
tbody tr:nth-child(even){background:#e4f3ee}summary,select,input{cursor:pointer;padding:12px}
summary{border-bottom:1px solid #d8e0df} details[data-status=Regression] b,details[data-status=Miss] b{color:#9f3523}
div{display:grid;grid-template-columns:1fr 1fr;gap:8px}section{background:white;padding:16px;white-space:pre-line}
section:before{display:block;content:'Previous'}section+section:before{content:'Phase 5D'}small{display:block;margin-top:1em}
@media(max-width:650px){div{grid-template-columns:1fr}}</style>
<b>DUKAANSAATHI BENCH / SARVAM 105B</b><h1>Phase 5D results</h1>
<p>Matched scenarios with the same isolated MongoDB test shop. The two text sets were previously evaluated. The audio sets repeat 16 of those tasks and should be interpreted separately.</p>
<article><table><thead><tr><th>Suite · build</th><th>Passed</th><th>Reply median</th><th>Reply p95</th><th>Transcript median</th><th>Audio median</th><th>Unexpected writes</th></tr></thead><tbody>"""+table+"""</tbody></table></article>
<h2>Audio delivery</h2><article><table><thead><tr><th>Build</th><th>Within 3 s</th><th>Slowest</th><th>Partial transcripts</th></tr></thead><tbody>"""+voice_table+"""</tbody></table></article>
<p>The final noise gate rejected 12 of 16 background-only segments in an offline check. Its output bytes and accept decisions matched the live replay build for all 32 spoken trials. The noise-only samples came from the same recording used for tuning.</p>
<p>Voice timings start at the final input packet. Audio time ends when generated audio reaches the client, before playback. Text timings include internal retries. Timings include slow requests and can vary with the provider and network.</p>
<p>Bulbul v3 synthetic speech with and without <a href="https://zenodo.org/records/1227121">DEMAND cafeteria noise</a> at +5 dB. No live microphone, speaker separation or real shopkeeper recordings. Pass rates measure task outcomes, not word accuracy.</p>
<h2>Compare individual answers</h2><select aria-label="Outcome" id="filter"><option value="">All outcomes</option><option>Regression</option><option>Recovered</option><option>Miss</option><option>Pass</option></select>
<input type="search" aria-label="Find scenario" placeholder="Find scenario" id="query">"""+details+"""
<script>function update(){const f=document.querySelector('#filter').value,q=document.querySelector('#query').value.toLowerCase();for(const d of document.querySelectorAll('details'))d.hidden=!!((f&&d.dataset.status!==f)||!d.textContent.toLowerCase().includes(q))}
document.addEventListener('input',update)</script></html>"""
    (here/'phase5d.html').write_text(html,encoding='utf8')

if __name__=='__main__':
    compare()
