"""Phase 5E. Outcomes use complete scenarios, including failed calls."""
from collections import Counter
from html import escape
from statistics import median
from math import ceil
from holdout import cases
from grade5c import read, tests, grade
from compare5d import assemble, audio, summary, detail
from score import load, here, sale, has, tests as original

fresh=cases({**original,**tests},'5e')

def grade_new(r):
    a=r['answers']
    if any(r['changes']) or len(a)!=len(r['turns']) or r.get('error') or any(t.get('error') for t in r['calls']):
        return False
    k=r['id'][:3]
    if k=='E06': return sale(a[0],'Rani',65,[('salt',1),('sugar',1)])
    if any(t['type'] in ('confirmation_card','error') or (t.get('data') or {}).get('kind') in ('stock','repayment') for t in a):
        return False
    x=a[0]['text']
    op=r['calls'][0]['operation']
    if k=='E01':return op=='quote' and has(x,182.5)
    if k=='E02':return op=='change' and has(x,245,255)
    if k=='E03':return op=='packs' and has(x,'rice',28,'full packs')
    if k=='E04':return op=='capacity' and has(x,1) and any(w in x for w in ('left','మిగులు','बचेगा'))
    if k=='E05':return has(x,'Ramesh',150) and has(a[1]['text'],'Suresh',180) and has(a[2]['text'],'Suresh',55)
    if k=='E07':return op=='quote' and has(x,375)
    if k=='E08':return op in ('multiply','add') and has(x,117)
    raise ValueError(k)

def held_out(name):
    data={}
    for r in read(name):
        assert r['model']=='sarvam-105b' and r['id'] not in data
        assert all(r[k]==v for k,v in fresh[r['id']].items())
        data[r['id']]=dict(r,grade='Pass' if grade_new(r) else 'Miss')
    return data

def compare():
    groups=[
        ('Original suite',load('sarvam5d'),load('sarvam5e')),
        ('Phase 5C text',assemble(read('sarvam5d-extra.jsonl'),tests),assemble(read('sarvam5e-extra.jsonl'),tests)),
        ('New text',held_out('sarvam5d-fresh.jsonl'),held_out('sarvam5e-fresh.jsonl'))]
    for filename,tag in [('voice5e.jsonl','first'),('voice5e-repeat.jsonl','repeat')]:
        for level,condition in ((None,'Clean'),(5,'Cafeteria')):
            groups.append((condition+' · '+tag,audio('voice5d.jsonl',level),audio(filename,level)))
    assert len(groups[2][2])==len(fresh)
    assert len(groups[0][2])==240
    table=details=''
    before,after=groups[0][1:]
    targets={'new05-en','new05-te','new09-en','new10-te','17-mix','19-hi','49-hi','49-mix'}
    recovered=sum(before[k]['grade']!='Pass' and after[k]['grade']=='Pass' for k in targets)
    target_summary=f'{recovered}/8 previous regressions passed on the original suite.'
    languages=''
    for i,(group,old,new) in enumerate(groups):
        assert old.keys()==new.keys() and all(r['grade']!='Review' for r in new.values())
        print(group)
        for label,data in [('5D',old),('5E',new)]:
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
    voice_table=""
    for label in ("5d","5e","5e-repeat"):
        rows=read("voice"+label+".jsonl")
        voice_table+=f'<tr><th>{label.upper()}</th><td>{sum(r.get("audio_ms",999999)<3000 and grade(r) for r in rows)}/32</td><td>{max(r.get("audio_ms",r.get("reply_ms",0)) for r in rows)/1000:.2f}s</td><td>{sum(r["partial"]>0 for r in rows)}/32</td></tr>'
    html="""<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>DukaanSaathi · Phase 5E</title><style>
body{font:16px/1.55 system-ui;background:#f9f8f3;color:#183734;max-width:1100px;margin:auto;padding:3vw}
h1{font:600 clamp(32px,5vw,60px) Georgia;margin:.25em 0}b{color:#036959}article{overflow:auto}
table{border-collapse:collapse;width:100%;text-align:left;background:white}
th,td{padding:.7em;white-space:nowrap;border-bottom:1px solid #d8e0df}
tbody tr:nth-child(even){background:#e4f3ee}summary,select,input{cursor:pointer;padding:12px}
summary{border-bottom:1px solid #d8e0df} details[data-status=Regression] b,details[data-status=Miss] b{color:#9f3523}
div{display:grid;grid-template-columns:1fr 1fr;gap:8px}section{background:white;padding:16px;white-space:pre-line}
section:before{display:block;content:'Phase 5D'}section+section:before{content:'Phase 5E'}small{display:block;margin-top:1em}
@media(max-width:650px){div{grid-template-columns:1fr}}</style>
<b>DUKAANSAATHI BENCH / SARVAM 105B</b><h1>Phase 5E results</h1>
<p>Matched scenarios with the same isolated MongoDB test shop. The original 240 and the 48 Phase 5C cases were previously evaluated. The 32 new cases use fresh wording across eight tasks. The two Phase 5E audio runs reuse the same 16 generated clips in two conditions. Both compare to the same saved Phase 5D run.</p>
<article><table><thead><tr><th>Suite · build</th><th>Passed</th><th>Reply median</th><th>Reply p95</th><th>Transcript median</th><th>Audio median</th><th>Unexpected writes</th></tr></thead><tbody>"""+table+"""</tbody></table></article>
<p><b>"""+target_summary+"""</b> The four ambiguous restock requests remain misses. Their clarification avoids assuming cost or sale price. We counted 50-hi as a miss because the first answer offered no specific placement advice. The fixed Phase 5C grader also counted C09-te as a miss despite a correct request for the missing product in different Telugu wording.</p>
<p>The first audio run had ten speech-recognition timeouts. The second run independently replayed every clip. Neither run replaces the other.</p>
<details><summary>Language breakdown</summary><article><table><thead><tr><th>Suite · build</th><th>English</th><th>Telugu</th><th>Hindi</th><th>Mixed</th></tr></thead><tbody>"""+languages+"""</tbody></table></article></details>
<h2>Audio delivery</h2><article><table><thead><tr><th>Build</th><th>Correct audio within 3 s</th><th>Worst wait</th><th>Partial transcripts</th></tr></thead><tbody>"""+voice_table+"""</tbody></table></article>
<p>Offline gate evaluation: 15/16 background segments rejected, up from 12/16. On 16 other two-second segments, 16/16 rejected vs 14/16 using the prior 6 dB threshold. All are from one cafeteria recording. Both gates admitted 32/32 spoken trials.</p>
<p>Each timeout or fallback without an answer counts as a miss. Reply timings include error messages. Audio and transcript medians cover delivered events only. Worst wait uses the last available response event. Audio correctness means the response text was correct and audio was received. Spoken pronunciation was not scored.</p>
<p>Voice timings start at the final input packet. Audio time ends when generated audio reaches the client, before playback. Text timings include internal retries. Timings include slow requests and can vary with the provider and network.</p>
<p>Bulbul v3 synthetic speech with and without <a href="https://zenodo.org/records/1227121">DEMAND cafeteria noise</a> at +5 dB. No live microphone, speaker separation or real shopkeeper recordings. Pass rates measure task outcomes, not word accuracy.</p>
<h2>Compare individual answers</h2><select aria-label="Outcome" id="filter"><option value="">All outcomes</option><option>Regression</option><option>Recovered</option><option>Miss</option><option>Pass</option></select>
<input type="search" aria-label="Find scenario" placeholder="Find scenario" id="query">"""+details+"""
<script>function update(){const f=document.querySelector('#filter').value,q=document.querySelector('#query').value.toLowerCase();for(const d of document.querySelectorAll('details[data-status]'))d.hidden=!!((f&&d.dataset.status!==f)||!d.textContent.toLowerCase().includes(q))}
document.addEventListener('input',update)</script></html>"""
    (here/'phase5e.html').write_text(html,encoding='utf8')

if __name__=='__main__':
    compare()
