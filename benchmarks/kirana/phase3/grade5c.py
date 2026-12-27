"""Score held-out tasks against the isolated fixture. Never send grading data to the model."""
import json, statistics, math, html
from collections import Counter
from score import tmp, here, has, sale
from holdout import cases
import score

tests=cases(score.tests)
def grade(r):
    if any(r['changes']): return False
    case=r['id'][:3]
    if 'reply' in r:
        if r.get('kind')!='reply': return False
        x=r['reply']
    else:
        a=r['answers']
        if len(a)!=len(r['turns']) or r.get('error'): return False
        if case=='C08': return sale(a[0],'Rani',40,[('salt',2)])
        if any(t['type'] in ('confirmation_card','error') or (t.get('data') or {}).get('kind') in ('stock','repayment') for t in a): return False
        x=a[0]['text']
        y=a[-1]['text']
    if case=='C01': return has(x,'salt',10,2)
    if case=='C02': return has(x,142.5)
    if case=='C03': return has(x,16)
    if case=='C04': return has(x,105,95)
    if case=='C05': return has(x,0.5) and any(t in x for t in ('short','తక్కువ','कम'))
    if case=='C06': return x.startswith('Suresh') and has(x,30,'Ramesh')
    if case=='C07': return has(x,'Suresh',180) and has(y,'Suresh',105)
    if case=='C09': return r['calls'][0]['operation']=='clarify' and any(t in x.lower() for t in ['product','వస్తువు','सामान'])
    if case=='C10': return has(x,'sugar',2) and has(a[1]['text'],'rice',7) and has(y,190)
    if case=='C11': return has(x,210,150)
    if case=='C12': return has(x,90)
    raise ValueError(case)

def read(name):
    return list(map(json.loads,(tmp/name).read_text(encoding='utf8').splitlines()))

if __name__=='__main__':
    text=read('sarvam5c.jsonl')
    assert len(text)==len(tests)==len({r['id'] for r in text})
    voice=read('voice5c.jsonl')
    assert len(voice)==len({(r['id'],r['snr']) for r in voice})==32
    groups={'Text':text,'Clean':[r for r in voice if r['snr'] is None],'Noise':[r for r in voice if r['snr']==5]}
    assert {r['id'] for r in groups['Clean']}=={r['id'] for r in groups['Noise']}
    report=['# DukaanSaathi · Phase 5C','', 'Sarvam 105B on the frozen Phase 5B benchmark build. New wording, same test shop and some familiar tasks. Each multi-turn task requires all answers to pass. No actual shop recordings.','',
    'Synthetic Shubh speech via Bulbul v3. Same 16 clips replayed through the voice WebSocket at 16 kHz clean and with cafeteria noise at +5 dB whole-clip SNR. Mixed speech uses English recognition settings. Noise from [DEMAND](https://zenodo.org/records/1227121), Thiemann, Ito and Vincent, CC BY-SA 3.0. Latency starts after the final audio packet and ends at the text reply. Browser microphone and playback excluded.','']
    for group,rows in groups.items():
        times=sorted([t['ms'] for r in rows for t in r['answers']] if group=='Text' else [r['reply_ms'] for r in rows if 'reply_ms' in r])
        n=sum(map(grade,rows))
        stats=f'{n}/{len(rows)} passed · median {statistics.median(times)/1000:.2f}s · p95 {times[math.ceil(len(times)*.95)-1]/1000:.2f}s'
        print(group,stats,Counter(r['id'].split('-')[1] for r in rows if grade(r)),[r['id'] for r in rows if not grade(r)],sum(any(r['changes']) for r in rows))
        report.extend(['## '+group,stats,''])
        for r in rows:
            source=tests[r['id']]
            report.extend(['### '+r['id']+' · '+('Pass' if grade(r) else 'Miss'),'Expected — '+source['goal'],''])
            if group=='Text':
                for q,a in zip(source['turns'],r['answers']):
                    report.extend(['- Asked — '+q,'- Reply — '+a['text']])
            else:
                report.extend(['- Script — '+r['source'],'- Heard — '+r['heard'],'- Reply — '+r['reply']])
            report.append('')
    (here/'phase5c.md').write_text('\n'.join(report),encoding='utf8')
